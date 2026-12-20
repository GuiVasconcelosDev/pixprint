package com.padaria.pixprint.job;

import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.ImpressaoService;

@Component
public class ReimpressaoScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReimpressaoScheduler.class);

    private final PedidoRepository repository;
    private final ImpressaoService impressaoService;

    @Value("${impressora.reimpressao-janela-minutos:120}")
    private long janelaMinutos;

    public ReimpressaoScheduler(PedidoRepository repository, ImpressaoService impressaoService) {
        this.repository = repository;
        this.impressaoService = impressaoService;
    }

    @Scheduled(fixedDelayString = "${impressora.reimpressao-intervalo-ms:15000}")
    public void reimprimirPedidosComErro() {
        OffsetDateTime limiteJanela = OffsetDateTime.now().minusMinutes(Math.max(janelaMinutos, 1));
        List<Pedido> pendentes = repository
                .findTop20ByStatusAndPagoEmGreaterThanEqualOrderByPagoEmAsc(
                        StatusPedido.ERRO_IMPRESSAO, limiteJanela);

        if (pendentes.isEmpty()) {
            return;
        }

        log.info("Encontrado(s) {} pedido(s) aguardando reimpressão.", pendentes.size());

        for (Pedido pendente : pendentes) {
            // Reconsulta para não reimprimir algo que o operador já baixou ou reimprimiu manualmente
            Pedido atual = repository.findById(pendente.getId()).orElse(null);
            if (atual == null || atual.getStatus() != StatusPedido.ERRO_IMPRESSAO) {
                continue;
            }

            try {
                impressaoService.imprimirFichaPao(atual);
            } catch (Exception e) {
                log.warn("Impressora ainda indisponível para a ficha {} ({}): {}",
                        atual.getCodigoFicha(), atual.getTxid(), e.getMessage());
                break;
            }

            atual.setStatus(StatusPedido.IMPRESSO);
            atual.setImpressoEm(OffsetDateTime.now());

            try {
                repository.save(atual);
                log.info("Ficha {} ({}) reimpressa com sucesso!", atual.getCodigoFicha(), atual.getTxid());
            } catch (OptimisticLockingFailureException e) {
                log.warn("Ficha {} já foi alterada por outro operador durante a reimpressão.",
                        atual.getCodigoFicha());
            }
        }
    }
}