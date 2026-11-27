package com.padaria.pixprint.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.service.PedidoService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/webhooks/pix")
public class PixWebhookController {

    private final PedidoService pedidoService;

    public PixWebhookController(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }

    @PostMapping
    public ResponseEntity<Void> receberNotificacao(@RequestBody @Valid PixWebHookPayload payload) {
        pedidoService.confirmarPagamentoEImpimir(payload.txid(), payload.endToEndId());
        return ResponseEntity.ok().build();
    }
}
