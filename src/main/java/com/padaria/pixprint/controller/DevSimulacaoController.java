package com.padaria.pixprint.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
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
        String base = "http://localhost:" + serverPort;

        Map<?, ?> pedido = restClient.get()
                .uri(base + "/api/pedidos/" + txid)
                .retrieve()
                .body(Map.class);

        if (pedido == null || pedido.get("valor") == null) {
            return ResponseEntity.notFound().build();
        }

        String valor = new BigDecimal(String.valueOf(pedido.get("valor")))
                .setScale(2).toPlainString();

        String fakeEndToEndId = "E" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 24)
                .toUpperCase();

        Map<String, Object> item = Map.of(
                "endToEndId", fakeEndToEndId,
                "txid", txid,
                "valor", valor,
                "horario", OffsetDateTime.now().toString(),
                "infoPagador", "simulacao"
        );

        restClient.post()
                .uri(base + "/api/webhooks/pix/pix?token=" + webhookSecret)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("pix", List.of(item)))
                .retrieve()
                .toBodilessEntity();

        return ResponseEntity.ok().build();
    }
}