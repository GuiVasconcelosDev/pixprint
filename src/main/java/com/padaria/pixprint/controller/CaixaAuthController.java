package com.padaria.pixprint.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/caixa")
public class CaixaAuthController {

    private record Sessao(String usuario, Instant expiraEm) {}
    private record TentativaLogin(int falhas, Instant bloqueadoAte) {}

    @Value("${caixa.usuario}")
    private String usuarioEsperado;

    @Value("${caixa.senha}")
    private String senhaEsperada;

    private final Map<String, Sessao> sessoesAtivas = new ConcurrentHashMap<>();
    private final Map<String, TentativaLogin> tentativasPorIp = new ConcurrentHashMap<>();

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        TentativaLogin registro = tentativasPorIp.get(ip);

        if (registro != null && registro.bloqueadoAte() != null && Instant.now().isBefore(registro.bloqueadoAte())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("erro", "Muitas tentativas incorretas. Aguarde 5 minutos."));
        }

        String usuario = body.getOrDefault("usuario", "");
        String senha = body.getOrDefault("senha", "");

        if (!credenciaisValidas(usuario, senha)) {
            int novasFalhas = (registro != null ? registro.falhas() : 0) + 1;
            Instant bloqueio = novasFalhas >= 5 ? Instant.now().plus(5, ChronoUnit.MINUTES) : null;
            tentativasPorIp.put(ip, new TentativaLogin(novasFalhas, bloqueio));

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Usuário ou senha inválidos."));
        }

        tentativasPorIp.remove(ip);
        String token = UUID.randomUUID().toString();
        sessoesAtivas.put(token, new Sessao(usuario, Instant.now().plus(12, ChronoUnit.HOURS)));

        return ResponseEntity.ok(Map.of("token", token, "usuario", usuario));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = "X-Caixa-Token", required = false) String token) {
        if (token != null) {
            sessoesAtivas.remove(token);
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