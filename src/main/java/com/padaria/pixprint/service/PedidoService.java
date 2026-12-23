package com.padaria.pixprint.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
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

    private static final BigDecimal VALOR_MINIMO_PIX = new BigDecimal("0.50");
    private static final BigDecimal VALOR_MAXIMO_PIX = new BigDecimal("50000.00");
    private static final BigDecimal VALOR_MAXIMO_DINHEIRO = new BigDecimal("5000.00");

    public record ResultadoVendaDinheiro(Pedido pedido, boolean reutilizada) {}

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
        if (valor == null || valor.compareTo(VALOR_MINIMO_PIX) < 0) {
            throw new IllegalArgumentException("Valor mínimo de R$ 0,50.");
        }
        if (valor.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Use no máximo 2 casas decimais.");
        }
        if (valor.compareTo(VALOR_MAXIMO_PIX) > 0) {
            throw new IllegalArgumentException("Valor acima do limite permitido.");
        }

        BigDecimal valorFinal = valor.setScale(2, RoundingMode.UNNECESSARY);
        CobrancaPixDto cobranca = pixGatewayService.gerarCobranca(valorFinal);

        Pedido pedido = new Pedido();
        pedido.setValor(valorFinal);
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
                salvo.getStatus());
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

        // Transação 1: grava e já reserva como IMPRIMINDO antes de acionar a impressora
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
            OffsetDateTime agora = OffsetDateTime.now();
            p.setEndToEndId(item.endToEndId());
            p.setPagoEm(item.horario() != null ? item.horario() : agora);
            p.setStatus(StatusPedido.IMPRIMINDO);
            p.setImpressaoIniciadaEm(agora);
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
            pedido.setImpressaoIniciadaEm(null);
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            pedido.setImpressaoIniciadaEm(null);
            log.error("Pix pago, mas falhou ao imprimir a ficha {}: {}", pedido.getCodigoFicha(), e.getMessage());
        }

        // Transação 2: erro aqui não deve devolver 500 ao Sicredi (pagamento já está salvo)
        try {
            transactionTemplate.executeWithoutResult(status -> pedidoRepository.save(pedido));
        } catch (OptimisticLockingFailureException e) {
            log.warn("Status da ficha {} já foi alterado por outro operador durante a impressão.",
                    pedido.getCodigoFicha());
        } catch (Exception e) {
            log.error("Falha ao atualizar status final da ficha {} (ficou em IMPRIMINDO): {}",
                    pedido.getCodigoFicha(), e.getMessage());
        }

        // Gancho assíncrono (Sicredi) para enriquecer nome_pagador fora do fluxo crítico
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
        return registrarVendaDinheiroComIdempotencia(valor, null).pedido();
    }

    public ResultadoVendaDinheiro registrarVendaDinheiroComIdempotencia(BigDecimal valor, String chaveIdempotencia) {
        if (valor == null || valor.signum() <= 0) {
            throw new IllegalArgumentException("Informe um valor maior que zero.");
        }
        if (valor.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Use no máximo 2 casas decimais.");
        }
        if (valor.compareTo(VALOR_MAXIMO_DINHEIRO) > 0) {
            throw new IllegalArgumentException("Valor acima do limite de R$ 5.000,00.");
        }

        String chaveLimpa = null;
        if (chaveIdempotencia != null && !chaveIdempotencia.isBlank()) {
            chaveLimpa = chaveIdempotencia.trim();
            if (!ID_PIX.matcher(chaveLimpa).matches()) {
                throw new IllegalArgumentException("Cabeçalho Idempotency-Key inválido.");
            }
            var existente = pedidoRepository.findByChaveIdempotencia(chaveLimpa);
            if (existente.isPresent()) {
                validarMesmoValor(existente.get(), valor.setScale(2, RoundingMode.UNNECESSARY));
                return new ResultadoVendaDinheiro(existente.get(), true);
            }
        }

        BigDecimal valorFinal = valor.setScale(2, RoundingMode.UNNECESSARY);
        String chaveFinal = chaveLimpa;

        Pedido pedido;
        try {
            pedido = transactionTemplate.execute(status -> {
                OffsetDateTime agora = OffsetDateTime.now();
                Pedido p = new Pedido();
                p.setFormaPagamento(FormaPagamento.DINHEIRO);
                p.setValor(valorFinal);
                p.setTxid("DIN" + UUID.randomUUID().toString().replace("-", ""));
                p.setChaveIdempotencia(chaveFinal);
                p.setCriadoEm(agora);
                p.setPagoEm(agora);
                p.setStatus(StatusPedido.IMPRIMINDO);
                p.setImpressaoIniciadaEm(agora);
                return pedidoRepository.saveAndFlush(p);
            });
        } catch (DataIntegrityViolationException e) {
            if (chaveFinal != null) {
                Pedido existente = pedidoRepository.findByChaveIdempotencia(chaveFinal)
                        .orElseThrow(() -> e);
                validarMesmoValor(existente, valorFinal);
                return new ResultadoVendaDinheiro(existente, true);
            }
            throw e;
        }

        try {
            impressaoService.imprimirFichaPao(pedido, false);
            pedido.setStatus(StatusPedido.IMPRESSO);
            pedido.setImpressoEm(OffsetDateTime.now());
            pedido.setImpressaoIniciadaEm(null);
        } catch (Exception e) {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
            pedido.setImpressaoIniciadaEm(null);
            log.error("Venda em dinheiro registrada, mas falhou ao imprimir ficha {}: {}",
                    pedido.getCodigoFicha(), e.getMessage());
        }

        try {
            Pedido salvo = transactionTemplate.execute(status -> pedidoRepository.save(pedido));
            return new ResultadoVendaDinheiro(salvo, false);
        } catch (OptimisticLockingFailureException e) {
            log.warn("Status da ficha {} já foi alterado por outro operador durante a impressão.",
                    pedido.getCodigoFicha());
            Pedido atual = pedidoRepository.findById(pedido.getId()).orElse(pedido);
            return new ResultadoVendaDinheiro(atual, false);
        } catch (Exception e) {
            log.error("Falha ao atualizar status final da venda em dinheiro {} (ficou em IMPRIMINDO): {}",
                    pedido.getCodigoFicha(), e.getMessage());
            Pedido atual = pedidoRepository.findById(pedido.getId()).orElse(pedido);
            return new ResultadoVendaDinheiro(atual, false);
        }
    }

    private void validarMesmoValor(Pedido existente, BigDecimal valorSolicitado) {
        if (existente.getValor().compareTo(valorSolicitado) != 0) {
            throw new IllegalStateException("Chave de idempotência já utilizada com outro valor.");
        }
    }
}