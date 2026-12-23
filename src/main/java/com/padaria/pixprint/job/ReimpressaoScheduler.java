package com.padaria.pixprint.job;

import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.ImpressaoService;

@Component
public class ReimpressaoScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReimpressaoScheduler.class);
    private static final long MINUTOS_IMPRESSAO_TRAVADA = 2L;

    private final PedidoRepository repository;
    private final ImpressaoService impressaoService;

    @Value("${impressora.reimpressao-janela-minutos:120}")
    private long janelaMinutos = 120L;

    public ReimpressaoScheduler(PedidoRepository repository, ImpressaoService impressaoService) {
        this.repository = repository;
        this.impressaoService = impressaoService;
    }

    @Scheduled(fixedDelayString = "${impressora.reimpressao-intervalo-ms:15000}")
    public void reimprimirPedidosComErro() {
        OffsetDateTime agora = OffsetDateTime.now();
        OffsetDateTime limiteJanela = agora.minusMinutes(Math.max(janelaMinutos, 1));

        long travados = repository.countByStatusAndImpressaoIniciadaEmLessThanAndPagoEmGreaterThanEqual(
                StatusPedido.IMPRIMINDO, agora.minusMinutes(MINUTOS_IMPRESSAO_TRAVADA), limiteJanela);
        if (travados > 0) {
            log.warn("Há {} ficha(s) presa(s) em IMPRIMINDO há mais de {} min. Verifique o papel e use reimpressão manual se não saiu.",
                    travados, MINUTOS_IMPRESSAO_TRAVADA);
        }

        List<Pedido> pendentes = repository
                .findTop20ByStatusAndPagoEmGreaterThanEqualOrderByPagoEmAsc(
                        StatusPedido.ERRO_IMPRESSAO, limiteJanela);

        if (pendentes.isEmpty()) {
            return;
        }

        log.info("Encontrado(s) {} pedido(s) aguardando reimpressão.", pendentes.size());

        for (Pedido pendente : pendentes) {
            // Reserva atômica ANTES de enviar bytes para impedir 2 fichas físicas simultâneas
            int reservado = repository.reservarParaImpressao(
                    pendente.getId(), List.of(StatusPedido.ERRO_IMPRESSAO), OffsetDateTime.now());
            if (reservado == 0) {
                continue;
            }

            Pedido atual = repository.findById(pendente.getId()).orElse(null);
            if (atual == null) {
                continue;
            }

            boolean segundaVia = atual.getImpressoEm() != null;

            try {
                impressaoService.imprimirFichaPao(atual, segundaVia);
            } catch (Exception e) {
                repository.marcarErroImpressao(atual.getId());
                log.warn("Impressora ainda indisponível para a ficha {} ({}): {}",
                        atual.getCodigoFicha(), atual.getTxid(), e.getMessage());
                break;
            }

            if (segundaVia) {
                repository.concluirReimpressao(atual.getId(), OffsetDateTime.now(), "sistema");
            } else {
                repository.concluirImpressao(atual.getId(), OffsetDateTime.now());
            }
            log.info("Ficha {} ({}) {} com sucesso!",
                    atual.getCodigoFicha(),
                    atual.getTxid(),
                    segundaVia ? "reimpressa (2ª via)" : "impressa");
        }
    }
}