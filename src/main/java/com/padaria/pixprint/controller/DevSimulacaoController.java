package com.padaria.pixprint.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/dev")
@Profile("dev")
@ConditionalOnProperty(name = "pix.gateway", havingValue = "mock")
public class DevSimulacaoController {

    @Value("${pix.webhook-secret}")
    private String webhookSecret;

    @Value("${server.port:8080}")
    private String serverPort;

    private final RestClient restClient = RestClient.create();

    @GetMapping("/status")
    public ResponseEntity<Map<String, Boolean>> modoSimulacaoAtivo() {
        return ResponseEntity.ok(Map.of("mock", true));
    }

    @PostMapping("/pagar/{txid}")
    public ResponseEntity<Void> simularPagamento(@PathVariable String txid) {
        String fakeEndToEndId = "E" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 24)
                .toUpperCase();

        restClient.post()
                .uri("http://localhost:" + serverPort + "/api/webhooks/pix?token=" + webhookSecret)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "txid", txid,
                        "endToEndId", fakeEndToEndId
                ))
                .retrieve()
                .toBodilessEntity();

        return ResponseEntity.ok().build();
    }
}