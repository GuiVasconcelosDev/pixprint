package com.padaria.pixprint.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.padaria.pixprint.dto.CriarPedidoRequest;
import com.padaria.pixprint.dto.PedidoResponse;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.PedidoService;

import jakarta.validation.Valid;

@Profile("dev")
@RestController
@RequestMapping("/api/pedidos")
public class PedidoController {

    private final PedidoRepository pedidoRepository;
    private final PedidoService pedidoService;

    public PedidoController(PedidoRepository pedidoRepository, PedidoService pedidoService) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoService = pedidoService;
    }

    @PostMapping
    public ResponseEntity<PedidoResponse> criar(@RequestBody @Valid CriarPedidoRequest request) {
        PedidoResponse response = pedidoService.criarPedido(request.valor());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{txid}")
    public ResponseEntity<PedidoResponse> buscarPorTxid(@PathVariable String txid) {
        return pedidoRepository.findByTxid(txid)
            .map(p -> ResponseEntity.ok(new PedidoResponse(p.getId(), p.getValor(), p.getTxid(), null, p.getStatus())))
            .orElse(ResponseEntity.notFound().build());
    }
}