package com.padaria.pixprint.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.padaria.pixprint.dto.CobrancaPixDto;
import com.padaria.pixprint.dto.PedidoResponse;
import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.util.NomePagadorUtils;

@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);
    private static final Pattern ID_PIX = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");
    private static final Pattern VALOR_PIX = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");

    private static final BigDecimal VALOR_MAXIMO_DINHEIRO = new BigDecimal("5000.00");

    private final PedidoRepository pedidoRepository;
    private final ImpressaoService impressaoService;
    private final PixGatewayService pixGatewayService;
    private final TransactionTemplate transactionTemplate;
    private final ConsultaPagadorPixService consultaPagadorPixService;

    public PedidoService(
            PedidoRepository pedidoRepository,
            ImpressaoService impressaoService,
            @Autowired(required = false) PixGatewayService pixGatewayService,
            TransactionTemplate transactionTemplate) {
        this(pedidoRepository, impressaoService, pixGatewayService, transactionTemplate, null);
    }

    @Autowired
    public PedidoService(
            PedidoRepository pedidoRepository,
            ImpressaoService impressaoService,
            @Autowired(required = false) PixGatewayService pixGatewayService,
            TransactionTemplate transactionTemplate,
            @Autowired(required = false) ConsultaPagadorPixService consultaPagadorPixService) {
        this.pedidoRepository = pedidoRepository;
        this.impressaoService = impressaoService;
        this.pixGatewayService = pixGatewayService;
        this.transactionTemplate = transactionTemplate;
        this.consultaPagadorPixService = consultaPagadorPixService;
    }

    public PedidoResponse criarPedido(BigDecimal valor) {
        if (pixGatewayService == null) {
            throw new IllegalStateException("Geração dinâmica de Pix desativada. Utilize o QR Code fixo do balcão.");
        }

        CobrancaPixDto cobranca = pixGatewayService.gerarCobranca(valor);

        Pedido pedido = new Pedido();
        pedido.setValor(valor);
        pedido.setTxid(cobranca.txid());
        pedido.setFormaPagamento(FormaPagamento.PIX);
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

        BigDecimal valor = new BigDecimal(item.valor()).setScale(2, RoundingMode.UNNECESSARY);
        if (valor.signum() <= 0) {
            throw new IllegalArgumentException("Pix com valor inválido");
        }

        String nomePagador = (item.pagador() != null)
                ? NomePagadorUtils.abreviar(item.pagador().nome())
                : null;

        // Transação 1: grava e faz flush antes de acionar a impressora
        Pedido pedido = transactionTemplate.execute(status -> {
            if (pedidoRepository.existsByEndToEndId(item.endToEndId())) {
                log.warn("Pix {} já processado anteriormente; ignorado.", item.endToEndId());
                return null;
            }

            boolean temTxid = item.txid() != null && !item.txid().isBlank();
            Pedido p = temTxid
                    ? pedidoRepository.findByTxid(item.txid()).orElseGet(Pedido::new)
                    : new Pedido();

            if (p.getId() != null) {
                if (p.getStatus() != StatusPedido.PENDENTE) {
                    log.warn("Pix {} para txid {} que já está {}; ignorado.",
                            item.endToEndId(), item.txid(), p.getStatus());
                    return null;
                }
                if (valor.compareTo(p.getValor()) != 0) {
                    throw new IllegalArgumentException(
                            "Valor pago (" + valor + ") diverge do pedido (" + p.getValor() + ")");
                }
            } else {
                p.setTxid(temTxid ? item.txid() : item.endToEndId());
                p.setValor(valor);
                p.setFormaPagamento(FormaPagamento.PIX);
                p.setCriadoEm(OffsetDateTime.now());
            }

            if (nomePagador != null) {
                p.setNomePagador(nomePagador);
            }
            p.setEndToEndId(item.endToEndId());
            p.setPagoEm(item.horario() != null ? item.horario() : OffsetDateTime.now());
            p.setStatus(StatusPedido.PAGO);
            return pedidoRepository.saveAndFlush(p);
        });

        if (pedido == null) {
            return;
        }

        // Impressão fora da transação para não prender conexão do pool
        try {
            impressaoService.imprimirFichaPao(pedido, false);
            pedido.setStatus(StatusPedido.IMPRESSO);
            pedido.setImpressoEm(OffsetDateTime.now());
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            log.error("Pix pago, mas falhou ao imprimir a ficha {}: {}", pedido.getCodigoFicha(), e.getMessage());
        }

        // Transação 2: atualiza o status sem sobrescrever baixa concorrente
        try {
            transactionTemplate.executeWithoutResult(status -> pedidoRepository.save(pedido));
        } catch (OptimisticLockingFailureException e) {
            log.warn("Status da ficha {} já foi alterado por outro operador durante a impressão.",
                    pedido.getCodigoFicha());
        }

        // Gancho opcional (ex.: Sicredi) para enriquecer nome_pagador fora do fluxo crítico
        if (pedido.getNomePagador() == null && consultaPagadorPixService != null) {
            try {
                consultaPagadorPixService.enriquecerNomePagadorAsync(pedido.getId(), pedido.getEndToEndId());
            } catch (Exception e) {
                log.warn("Falha ao agendar consulta do pagador da ficha {}: {}",
                        pedido.getCodigoFicha(), e.getMessage());
            }
        }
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

        Pedido pedido = transactionTemplate.execute(status -> {
            OffsetDateTime agora = OffsetDateTime.now();
            Pedido p = new Pedido();
            p.setFormaPagamento(FormaPagamento.DINHEIRO);
            p.setValor(valorFinal);
            p.setTxid("DIN" + UUID.randomUUID().toString().replace("-", ""));
            p.setCriadoEm(agora);
            p.setPagoEm(agora);
            p.setStatus(StatusPedido.PAGO);
            return pedidoRepository.saveAndFlush(p);
        });

        try {
            impressaoService.imprimirFichaPao(pedido, false);
            pedido.setStatus(StatusPedido.IMPRESSO);
            pedido.setImpressoEm(OffsetDateTime.now());
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            log.error("Venda em dinheiro registrada, mas falhou ao imprimir ficha {}: {}",
                    pedido.getCodigoFicha(), e.getMessage());
        }

        try {
            return transactionTemplate.execute(status -> pedidoRepository.save(pedido));
        } catch (OptimisticLockingFailureException e) {
            log.warn("Status da ficha {} já foi alterado por outro operador durante a impressão.",
                    pedido.getCodigoFicha());
            return pedido;
        }
    }
}