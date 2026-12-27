package com.padaria.pixprint.controller;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.LoginRequest;
import com.padaria.pixprint.model.PerfilCaixa;
import com.padaria.pixprint.model.UsuarioCaixa;
import com.padaria.pixprint.service.UsuarioCaixaService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/caixa")
public class CaixaAuthController {

    private static final Logger log = LoggerFactory.getLogger(CaixaAuthController.class);

    private static final int MAX_FALHAS_USUARIO = 5;
    private static final int MAX_FALHAS_IP = 30;
    private static final int MAX_TENTATIVAS_RASTREADAS = 2000;
    private static final Duration BLOQUEIO = Duration.ofMinutes(5);
    private static final Duration VALIDADE_SESSAO_OPERADOR = Duration.ofHours(12);
    private static final Duration VALIDADE_SESSAO_DONO = Duration.ofMinutes(30);
    private static final Duration ESQUECER_FALHAS_APOS = Duration.ofMinutes(15);

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();

    public record SessaoAtiva(String usuario, PerfilCaixa perfil, Instant expiraEm) {}
    private record TentativaLogin(int falhas, Instant bloqueadoAte, Instant ultimaFalha) {}

    @Value("${caixa.max-sessoes:50}")
    private int maxSessoes = 50;

    private final AuditoriaService auditoria;
    private final UsuarioCaixaService usuarioService;
    private final Map<String, SessaoAtiva> sessoesAtivas = new ConcurrentHashMap<>();
    private final Map<String, TentativaLogin> tentativas = new ConcurrentHashMap<>();

    public CaixaAuthController(AuditoriaService auditoria, UsuarioCaixaService usuarioService) {
        this.auditoria = auditoria;
        this.usuarioService = usuarioService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody @Valid LoginRequest body, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        Instant agora = Instant.now();

        String usuario = UsuarioCaixaService.normalizarUsuario(body.usuario());
        String senha = Objects.toString(body.senha(), "");
        String chaveUsuario = "u:" + ip + "|" + usuario;
        String chaveIp = "ip:" + ip;

        if (estaBloqueado(chaveIp, agora) || estaBloqueado(chaveUsuario, agora)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("erro", "Muitas tentativas incorretas. Aguarde 5 minutos."));
        }

        Optional<UsuarioCaixa> autenticado = usuarioService.autenticar(usuario, senha);
        if (autenticado.isEmpty()) {
            TentativaLogin tUser = registrarFalha(chaveUsuario, MAX_FALHAS_USUARIO, agora);
            TentativaLogin tIp = registrarFalha(chaveIp, MAX_FALHAS_IP, agora);

            if ((tUser != null && tUser.bloqueadoAte() != null && tUser.falhas() > MAX_FALHAS_USUARIO)
                    || (tIp != null && tIp.bloqueadoAte() != null && tIp.falhas() > MAX_FALHAS_IP)) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(Map.of("erro", "Muitas tentativas incorretas. Aguarde 5 minutos."));
            }

            // Evita gravar senha digitada por engano no campo de usuário em logs/auditoria
            String usuarioAudit = usuarioService.existeUsuario(usuario) ? usuario : "(nao-reconhecido)";
            int numTentativa = tUser != null ? tUser.falhas() : 0;
            log.warn("Falha de login do caixa: ip={} usuario={} tentativa={}", ip, usuarioAudit, numTentativa);
            auditoria.registrar(usuarioAudit, "LOGIN_FALHA", null, "tentativa " + numTentativa, ip);

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Usuário ou senha inválidos."));
        }

        UsuarioCaixa user = autenticado.get();
        tentativas.remove(chaveUsuario);
        String token = gerarToken();
        Duration validade = (user.getPerfil() == PerfilCaixa.DONO)
                ? VALIDADE_SESSAO_DONO
                : VALIDADE_SESSAO_OPERADOR;
        Instant expiraEm = agora.plus(validade);

        inserirSessaoComLimite(token, new SessaoAtiva(user.getUsuario(), user.getPerfil(), expiraEm), agora);

        log.info("Login do caixa: usuario={} perfil={} ip={}", user.getUsuario(), user.getPerfil(), ip);
        auditoria.registrar(user.getUsuario(), "LOGIN_OK", null, "perfil=" + user.getPerfil().name(), ip);

        return ResponseEntity.ok(Map.of(
                "token", token,
                "usuario", user.getUsuario(),
                "perfil", user.getPerfil().name(),
                "expiraEm", expiraEm.toString()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = "X-Caixa-Token", required = false) String token,
                                       HttpServletRequest request) {
        if (token != null) {
            SessaoAtiva sessao = sessoesAtivas.remove(token);
            if (sessao != null) {
                auditoria.registrar(sessao.usuario(), "LOGOUT", null, null, request.getRemoteAddr());
            }
        }
        return ResponseEntity.ok().build();
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, String>> me(@RequestHeader("X-Caixa-Token") String token) {
        SessaoAtiva sessao = getSessao(token);
        if (sessao == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Sessão expirada ou não autenticada."));
        }
        return ResponseEntity.ok(Map.of(
                "usuario", sessao.usuario(),
                "perfil", sessao.perfil().name(),
                "expiraEm", sessao.expiraEm().toString()));
    }

    public boolean isSessaoValida(String token) {
        return getSessao(token) != null;
    }

    public SessaoAtiva getSessao(String token) {
        if (token == null || token.isBlank()) return null;
        SessaoAtiva sessao = sessoesAtivas.get(token);
        if (sessao == null) return null;
        if (Instant.now().isAfter(sessao.expiraEm())) {
            sessoesAtivas.remove(token, sessao);
            return null;
        }
        return sessao;
    }

    public String getUsuarioDaSessao(String token) {
        SessaoAtiva sessao = getSessao(token);
        return sessao != null ? sessao.usuario() : null;
    }

    public PerfilCaixa getPerfilDaSessao(String token) {
        SessaoAtiva sessao = getSessao(token);
        return sessao != null ? sessao.perfil() : null;
    }

    public void encerrarSessoesDoUsuario(String usuario) {
        String norm = UsuarioCaixaService.normalizarUsuario(usuario);
        sessoesAtivas.values().removeIf(s -> s.usuario().equals(norm));
    }

    @Scheduled(fixedDelay = 600_000)
    public void limparExpirados() {
        Instant agora = Instant.now();
        sessoesAtivas.values().removeIf(s -> agora.isAfter(s.expiraEm()));
        tentativas.values().removeIf(t ->
                agora.isAfter(t.ultimaFalha().plus(ESQUECER_FALHAS_APOS))
                        && (t.bloqueadoAte() == null || agora.isAfter(t.bloqueadoAte())));
    }

    private boolean estaBloqueado(String chave, Instant agora) {
        TentativaLogin registro = tentativas.get(chave);
        if (registro != null && registro.bloqueadoAte() != null) {
            if (agora.isBefore(registro.bloqueadoAte())) {
                return true;
            }
            tentativas.remove(chave, registro);
        }
        return false;
    }

    private TentativaLogin registrarFalha(String chave, int limite, Instant agora) {
        if (!tentativas.containsKey(chave) && tentativas.size() >= MAX_TENTATIVAS_RASTREADAS) {
            limparExpirados();
            if (tentativas.size() >= MAX_TENTATIVAS_RASTREADAS) {
                return null;
            }
        }
        return tentativas.compute(chave, (k, atual) -> {
            if (atual != null && atual.bloqueadoAte() != null && agora.isBefore(atual.bloqueadoAte())) {
                return new TentativaLogin(atual.falhas() + 1, atual.bloqueadoAte(), agora);
            }
            int falhasAnteriores = 0;
            if (atual != null) {
                boolean bloqueioExpirado = atual.bloqueadoAte() != null;
                boolean janelaExpirada = agora.isAfter(atual.ultimaFalha().plus(ESQUECER_FALHAS_APOS));
                if (!bloqueioExpirado && !janelaExpirada) {
                    falhasAnteriores = atual.falhas();
                }
            }
            int novasFalhas = falhasAnteriores + 1;
            Instant bloqueio = novasFalhas >= limite ? agora.plus(BLOQUEIO) : null;
            return new TentativaLogin(novasFalhas, bloqueio, agora);
        });
    }

    private synchronized void inserirSessaoComLimite(String token, SessaoAtiva novaSessao, Instant agora) {
        int limite = Math.max(maxSessoes, 1);
        if (sessoesAtivas.size() >= limite) {
            sessoesAtivas.values().removeIf(s -> agora.isAfter(s.expiraEm()));
        }
        while (sessoesAtivas.size() >= limite) {
            var maisAntiga = sessoesAtivas.entrySet().stream()
                    .min(Comparator.comparing(e -> e.getValue().expiraEm()))
                    .map(Map.Entry::getKey);
            if (maisAntiga.isPresent()) {
                sessoesAtivas.remove(maisAntiga.get());
            } else {
                break;
            }
        }
        sessoesAtivas.put(token, novaSessao);
    }

    private String gerarToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return TOKEN_ENCODER.encodeToString(bytes);
    }
}