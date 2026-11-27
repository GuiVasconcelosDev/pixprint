package com.padaria.pixprint.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.padaria.pixprint.dto.CobrancaPixDto;
import com.padaria.pixprint.dto.PedidoResponse;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;

@Service
public class PedidoService {

    private final PedidoRepository pedidoRepository;
    private final ImpressaoService impressaoService;
    private final PixGatewayService pixGatewayService;

    public PedidoService(PedidoRepository pedidoRepository, ImpressaoService impressaoService, PixGatewayService pixGatewayService) {
        this.pedidoRepository = pedidoRepository;
        this.impressaoService = impressaoService;
        this.pixGatewayService = pixGatewayService;
    }

    public PedidoResponse criarPedido(BigDecimal valor) {
    CobrancaPixDto cobranca = pixGatewayService.gerarCobranca(valor);

    Pedido pedido = new Pedido();
    pedido.setValor(valor);
    pedido.setTxid(cobranca.txid());
    pedido.setStatus(StatusPedido.PENDENTE);
    pedido.setCriadoEm(LocalDateTime.now());

    Pedido salvo = pedidoRepository.save(pedido);

    return new PedidoResponse(
            salvo.getId(),
            salvo.getValor(),
            salvo.getTxid(),
            cobranca.qrCodeCopiaECola(),
            salvo.getStatus()
    );
}

    @Transactional
    public void confirmarPagamentoEImpimir(String txid, String endToEndId) {

        if (pedidoRepository.existsByEndToEndId(endToEndId)) {
            return;
        }

        Pedido pedido = pedidoRepository.findByTxid(txid)
            .orElseThrow(() -> new IllegalArgumentException("Pedido não encontrado para txid: " + txid));


        if (pedido.getStatus() != StatusPedido.PENDENTE) {
            return;
        }

        pedido.setEndToEndId(endToEndId);
        pedido.setStatus(StatusPedido.PAGO);
        pedido.setPagoEm(LocalDateTime.now());
        pedidoRepository.save(pedido);

        try {
            impressaoService.imprimirFichaPao(pedido);
            pedido.setStatus(StatusPedido.IMPRESSO);
            pedido.setImpressoEm(LocalDateTime.now());
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
        }
        pedidoRepository.save(pedido);
    }
}
