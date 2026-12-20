package com.padaria.pixprint.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.padaria.pixprint.dto.CobrancaPixDto;
import com.padaria.pixprint.dto.PedidoResponse;
import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;

@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);
    private static final Pattern ID_PIX = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");
    private static final Pattern VALOR_PIX = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");

    
    private static final BigDecimal VALOR_MAXIMO_DINHEIRO = new BigDecimal("5000.00");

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
        if (item == null || item.endToEndId() == null || item.endToEndId().isBlank()) {
            throw new IllegalArgumentException("Pix sem endToEndId");
        }
        if (item.valor() == null || item.valor().isBlank()) {
            throw new IllegalArgumentException("Pix sem valor");
        }
        
        if (!ID_PIX.matcher(item.endToEndId()).matches()) {
            throw new IllegalArgumentException("endToEndId com formato inválido");
        }
        if (item.txid() != null && !item.txid().isBlank() && !ID_PIX.matcher(item.txid()).matches()) {
            throw new IllegalArgumentException("txid com formato inválido");
        }
        if (!VALOR_PIX.matcher(item.valor()).matches()) {
            throw new IllegalArgumentException("Pix com valor em formato inválido");
        }
        BigDecimal valor = new BigDecimal(item.valor());
        if (valor.signum() <= 0) {
            throw new IllegalArgumentException("Pix com valor inválido");
        }

        if (pedidoRepository.existsByEndToEndId(item.endToEndId())) {
            log.warn("Pix {} já processado anteriormente; ignorado.", item.endToEndId());
            return;
        }

        boolean temTxid = item.txid() != null && !item.txid().isBlank();
        Pedido pedido = temTxid ? pedidoRepository.findByTxid(item.txid()).orElseGet(Pedido::new) : new Pedido();

        if (pedido.getId() != null && pedido.getStatus() != StatusPedido.PENDENTE) {
            log.warn("Pix {} para txid {} que já está {}; ignorado.",
                    item.endToEndId(), item.txid(), pedido.getStatus());
            return;
        }

        if (pedido.getId() == null) {
            pedido.setTxid(temTxid ? item.txid() : item.endToEndId());
            pedido.setValor(valor);
            pedido.setCriadoEm(OffsetDateTime.now());
        }

        pedido.setEndToEndId(item.endToEndId());
        pedido.setPagoEm(item.horario() != null ? item.horario() : OffsetDateTime.now());
        pedido.setStatus(StatusPedido.PAGO);
        pedido = pedidoRepository.save(pedido);

        try {
            impressaoService.imprimirFichaPao(pedido, false);
            pedido.setStatus(StatusPedido.IMPRESSO);
            pedido.setImpressoEm(OffsetDateTime.now());
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            log.error("Pix pago, mas falhou ao imprimir a ficha {}: {}", pedido.getCodigoFicha(), e.getMessage());
        }

        pedidoRepository.save(pedido);
    }

    
    public Pedido registrarVendaDinheiro(BigDecimal valor) {
        if (valor == null || valor.signum() <= 0) {
            throw new IllegalArgumentException("Informe um valor maior que zero.");
        }
        if (valor.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Use no máximo 2 casas decimais.");
        }
        if (valor.compareTo(VALOR_MAXIMO_DINHEIRO) > 0) {
            throw new IllegalArgumentException("Valor acima do limite de R$ 5.000,00.");
        }
        BigDecimal valorFinal = valor.setScale(2, RoundingMode.UNNECESSARY);

        OffsetDateTime agora = OffsetDateTime.now();
        Pedido pedido = new Pedido();
        pedido.setFormaPagamento(FormaPagamento.DINHEIRO);
        pedido.setValor(valorFinal);
        pedido.setTxid("DIN" + UUID.randomUUID().toString().replace("-", ""));
        pedido.setCriadoEm(agora);
        pedido.setPagoEm(agora);
        pedido.setStatus(StatusPedido.PAGO);
        pedido = pedidoRepository.save(pedido);

        try {
            impressaoService.imprimirFichaPao(pedido, false);
            pedido.setStatus(StatusPedido.IMPRESSO);
            pedido.setImpressoEm(OffsetDateTime.now());
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            log.error("Venda em dinheiro registrada, mas falhou ao imprimir ficha {}: {}",
                    pedido.getCodigoFicha(), e.getMessage());
        }

        return pedidoRepository.save(pedido);
    }
}