package com.padaria.pixprint.controller;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.PedidoService;

@RestController
@RequestMapping("/api/dev")
@Profile("dev")
@ConditionalOnProperty(name = "pix.gateway", havingValue = "mock")
public class DevSimulacaoController {

    private static final Pattern TXID = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");

    private final PedidoRepository pedidoRepository;
    private final PedidoService pedidoService;

    public DevSimulacaoController(PedidoRepository pedidoRepository, PedidoService pedidoService) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoService = pedidoService;
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Boolean>> modoSimulacaoAtivo() {
        return ResponseEntity.ok(Map.of("mock", true));
    }

    @PostMapping("/pagar/{txid}")
    public ResponseEntity<Void> simularPagamento(@PathVariable String txid) {
        if (txid == null || !TXID.matcher(txid).matches()) {
            return ResponseEntity.badRequest().build();
        }

        var pedidoOpt = pedidoRepository.findByTxid(txid);
        if (pedidoOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        String valor = pedidoOpt.get().getValor().setScale(2).toPlainString();
        String fakeEndToEndId = "E" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 24)
                .toUpperCase();

        var item = new PixWebHookPayload.PixItem(
                fakeEndToEndId,
                txid,
                valor,
                OffsetDateTime.now(),
                "simulacao",
                new PixWebHookPayload.Pagador("João da Silva"));

        pedidoService.processarPixRecebido(item);
        return ResponseEntity.ok().build();
    }
}