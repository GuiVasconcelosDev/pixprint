package com.padaria.pixprint.service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.padaria.pixprint.dto.CobrancaPixDto;
import com.padaria.pixprint.dto.PedidoResponse;
import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;

@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);

    private final PedidoRepository pedidoRepository;
    private final ImpressaoService impressaoService;
    private final PixGatewayService pixGatewayService;

    public PedidoService(
            PedidoRepository pedidoRepository,
            ImpressaoService impressaoService,
            @Autowired(required = false) PixGatewayService pixGatewayService) {
        this.pedidoRepository = pedidoRepository;
        this.impressaoService = impressaoService;
        this.pixGatewayService = pixGatewayService;
    }

    public PedidoResponse criarPedido(BigDecimal valor) {
        if (pixGatewayService == null) {
            throw new IllegalStateException("Geração dinâmica de Pix desativada. Utilize o QR Code fixo do balcão.");
        }

        CobrancaPixDto cobranca = pixGatewayService.gerarCobranca(valor);

        Pedido pedido = new Pedido();
        pedido.setValor(valor);
        pedido.setTxid(cobranca.txid());
        pedido.setStatus(StatusPedido.PENDENTE);
        pedido.setCriadoEm(OffsetDateTime.now());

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
    public void processarPixRecebido(PixWebHookPayload.PixItem item) {
        if (item.endToEndId() != null && pedidoRepository.existsByEndToEndId(item.endToEndId())) {
            log.info("Pix já processado anteriormente (idempotência): {}", item.endToEndId());
            return;
        }

        Pedido pedido = (item.txid() != null && !item.txid().isBlank())
                ? pedidoRepository.findByTxid(item.txid()).orElseGet(Pedido::new)
                : new Pedido();

        if (pedido.getId() == null) {
            pedido.setTxid(item.txid() != null && !item.txid().isBlank()
                    ? item.txid()
                    : item.endToEndId());
            pedido.setValor(new BigDecimal(item.valor()));
            pedido.setCriadoEm(OffsetDateTime.now());
        }

        pedido.setEndToEndId(item.endToEndId());
        pedido.setPagoEm(item.horario() != null ? item.horario() : OffsetDateTime.now());
        pedido.setStatus(StatusPedido.PAGO);
        pedido = pedidoRepository.save(pedido);

        try {
            impressaoService.imprimirFichaPao(pedido, false);
            pedido.setStatus(StatusPedido.IMPRESSO);
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            log.error("Pix pago, mas falhou ao imprimir ficha {}: {}", pedido.getTxid(), e.getMessage());
        }

        pedidoRepository.save(pedido);
    }
}