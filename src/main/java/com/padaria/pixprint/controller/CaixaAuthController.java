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

@RestController
@RequestMapping("/api/caixa")
public class CaixaAuthController {

    @Value("${caixa.usuario}")
    private String usuarioEsperado;

    @Value("${caixa.senha}")
    private String senhaEsperada;

    private final Map<String, Instant> sessoesAtivas = new ConcurrentHashMap<>();

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String usuario = body.getOrDefault("usuario", "");
        String senha = body.getOrDefault("senha", "");

        if (!credenciaisValidas(usuario, senha)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Usuário ou senha inválidos."));
        }

        String token = UUID.randomUUID().toString();
        sessoesAtivas.put(token, Instant.now().plus(12, ChronoUnit.HOURS));

        return ResponseEntity.ok(Map.of("token", token));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = "X-Caixa-Token", required = false) String token) {
        if (token != null) {
            sessoesAtivas.remove(token);
        }
        return ResponseEntity.ok().build();
    }

    public boolean isSessaoValida(String token) {
        if (token == null || token.isBlank()) return false;
        Instant expiraEm = sessoesAtivas.get(token);
        if (expiraEm == null) return false;
        if (Instant.now().isAfter(expiraEm)) {
            sessoesAtivas.remove(token);
            return false;
        }
        return true;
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