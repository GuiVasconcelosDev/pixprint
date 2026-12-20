package com.padaria.pixprint.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/caixa")
public class CaixaAuthController {

    private static final Logger log = LoggerFactory.getLogger(CaixaAuthController.class);

    private static final int MAX_FALHAS = 5;
    private static final Duration BLOQUEIO = Duration.ofMinutes(5);
    private static final Duration VALIDADE_SESSAO = Duration.ofHours(12);
    private static final Duration ESQUECER_FALHAS_APOS = Duration.ofMinutes(15);

    private record Sessao(String usuario, Instant expiraEm) {}
    private record TentativaLogin(int falhas, Instant bloqueadoAte, Instant ultimaFalha) {}

    @Value("${caixa.usuario}")
    private String usuarioEsperado;

    @Value("${caixa.senha}")
    private String senhaEsperada;

    private final AuditoriaService auditoria;
    private final Map<String, Sessao> sessoesAtivas = new ConcurrentHashMap<>();
    private final Map<String, TentativaLogin> tentativasPorIp = new ConcurrentHashMap<>();

    public CaixaAuthController(AuditoriaService auditoria) {
        this.auditoria = auditoria;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody @Valid LoginRequest body, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        Instant agora = Instant.now();
        TentativaLogin registro = tentativasPorIp.get(ip);

        if (registro != null && registro.bloqueadoAte() != null) {
            if (agora.isBefore(registro.bloqueadoAte())) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(Map.of("erro", "Muitas tentativas incorretas. Aguarde 5 minutos."));
            }
            tentativasPorIp.remove(ip);
            registro = null;
        }

        String usuario = Objects.toString(body.usuario(), "");
        String senha = Objects.toString(body.senha(), "");

        if (!credenciaisValidas(usuario, senha)) {
            int novasFalhas = (registro != null ? registro.falhas() : 0) + 1;
            Instant bloqueio = novasFalhas >= MAX_FALHAS ? agora.plus(BLOQUEIO) : null;
            tentativasPorIp.put(ip, new TentativaLogin(novasFalhas, bloqueio, agora));

            String usuarioSeguro = AuditoriaService.limpar(usuario, 100);
            log.warn("Falha de login do caixa: ip={} usuario={} tentativa={}", ip, usuarioSeguro, novasFalhas);
            auditoria.registrar(usuarioSeguro, "LOGIN_FALHA", null, "tentativa " + novasFalhas, ip);

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Usuário ou senha inválidos."));
        }

        tentativasPorIp.remove(ip);
        String token = UUID.randomUUID().toString();
        sessoesAtivas.put(token, new Sessao(usuario, agora.plus(VALIDADE_SESSAO)));
        log.info("Login do caixa: usuario={} ip={}", usuario, ip);
        auditoria.registrar(usuario, "LOGIN_OK", null, null, ip);

        return ResponseEntity.ok(Map.of("token", token, "usuario", usuario));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = "X-Caixa-Token", required = false) String token,
                                       HttpServletRequest request) {
        if (token != null) {
            Sessao sessao = sessoesAtivas.remove(token);
            if (sessao != null) {
                auditoria.registrar(sessao.usuario(), "LOGOUT", null, null, request.getRemoteAddr());
            }
        }
        return ResponseEntity.ok().build();
    }

    public boolean isSessaoValida(String token) {
        return getUsuarioDaSessao(token) != null;
    }

    public String getUsuarioDaSessao(String token) {
        if (token == null || token.isBlank()) return null;
        Sessao sessao = sessoesAtivas.get(token);
        if (sessao == null) return null;
        if (Instant.now().isAfter(sessao.expiraEm())) {
            sessoesAtivas.remove(token);
            return null;
        }
        return sessao.usuario();
    }


    @Scheduled(fixedDelay = 600_000)
    public void limparExpirados() {
        Instant agora = Instant.now();
        sessoesAtivas.values().removeIf(s -> agora.isAfter(s.expiraEm()));
        tentativasPorIp.values().removeIf(t ->
                agora.isAfter(t.ultimaFalha().plus(ESQUECER_FALHAS_APOS))
                        && (t.bloqueadoAte() == null || agora.isAfter(t.bloqueadoAte())));
    }

    private boolean credenciaisValidas(String user, String pass) {
        if (senhaEsperada == null || senhaEsperada.isBlank()) return false;
        boolean userOk = MessageDigest.isEqual(
                usuarioEsperado.getBytes(StandardCharsets.UTF_8),
                user.getBytes(StandardCharsets.UTF_8));
        boolean passOk = MessageDigest.isEqual(
                senhaEsperada.getBytes(StandardCharsets.UTF_8),
                pass.getBytes(StandardCharsets.UTF_8));
        return userOk && passOk;
    }
}