package com.padaria.pixprint.controller;

import com.padaria.pixprint.dto.FechamentoCaixaResponse;
import com.padaria.pixprint.dto.ItemCaixaResponse;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.ImpressaoService;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/caixa")
public class CaixaController {

    private final PedidoRepository repository;
    private final ImpressaoService impressaoService;

    public CaixaController(PedidoRepository repository, ImpressaoService impressaoService) {
        this.repository = repository;
        this.impressaoService = impressaoService;
    }

    @PostMapping("/reimprimir/{txid}")
    public ResponseEntity<?> reimprimirFicha(@PathVariable String txid) {
        Pedido pedido = repository.findByTxid(txid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido não encontrado."));

                if (pedido.getStatus() == StatusPedido.PENDENTE) {
                        return ResponseEntity.badRequest()
                                .body(Map.of("erro","Não é possivel imprimir uma ficha ainda não paga."));
                }

                try {
                        impressaoService.imprimirFichaPao(pedido);
                        pedido.setStatus(StatusPedido.IMPRESSO);
                        repository.save(pedido);
                        return ResponseEntity.ok(Map.of("mensagem", "Ficha reimpressa com sucesso."));
                } catch (Exception e) {
                        pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
                        repository.save(pedido);
                        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                                .body(Map.of("erro", "Falha física na impressora: " + e.getMessage()));
                }
    }

    @GetMapping("/fechamento")
    public ResponseEntity<FechamentoCaixaResponse> fecharCaixa(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {

        LocalDate diaConsulta = (data != null) ? data : LocalDate.now();
        LocalDateTime inicioDia = diaConsulta.atStartOfDay();
        LocalDateTime fimDia = diaConsulta.atTime(LocalTime.MAX);

        List<StatusPedido> statuses = List.of(
                StatusPedido.PAGO,
                StatusPedido.IMPRESSO,
                StatusPedido.ERRO_IMPRESSAO
        );

        List<Pedido> pedidosPagos = repository.findByStatusInAndPagoEmBetweenOrderByPagoEmDesc(
                statuses, inicioDia, fimDia
        );

        BigDecimal totalVendido = pedidosPagos.stream()
                .map(Pedido::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ItemCaixaResponse> itens = pedidosPagos.stream()
                .map(p -> new ItemCaixaResponse(
                        p.getId(),
                        p.getTxid(),
                        p.getValor(),
                        p.getStatus(),
                        p.getPagoEm(),
                        p.getImpressoEm()
                ))
                .toList();

        return ResponseEntity.ok(new FechamentoCaixaResponse(
                diaConsulta,
                itens.size(),
                totalVendido,
                itens
        ));
    }
}