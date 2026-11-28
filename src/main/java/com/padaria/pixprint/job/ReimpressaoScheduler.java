package com.padaria.pixprint.job;

import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.ImpressaoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;

@Component
public class ReimpressaoScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReimpressaoScheduler.class);

    private final PedidoRepository repository;
    private final ImpressaoService impressaoService;

    public ReimpressaoScheduler(PedidoRepository repository, ImpressaoService impressaoService) {
        this.repository = repository;
        this.impressaoService = impressaoService;
    }

    @Scheduled(fixedDelayString = "${impressora.reimpressao-intervalo-ms:15000}")
    public void reimprimirPedidosComErro() {
        List<Pedido> pendentes = repository.findByStatusOrderByPagoEmAsc(StatusPedido.ERRO_IMPRESSAO);

        if (pendentes.isEmpty()) {
            return;
        }

        log.info("Encontrado(s) {} pedido(s) aguardando reimpressão.", pendentes.size());

        for (Pedido pedido : pendentes) {
            try {
                impressaoService.imprimirFichaPao(pedido);

                pedido.setStatus(StatusPedido.IMPRESSO);
                pedido.setImpressoEm(OffsetDateTime.now());
                repository.save(pedido);

                log.info("Pedido {} reimpresso com sucesso!", pedido.getTxid());
            } catch (Exception e) {
                log.warn("Impressora ainda indisponível para o pedido {}: {}", pedido.getTxid(), e.getMessage());
                break;
            }
        }
    }
}