package com.padaria.pixprint.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.padaria.pixprint.dto.PainelResponse;
import com.padaria.pixprint.dto.PainelResponse.UltimoPagamento;
import com.padaria.pixprint.dto.PainelResponse.VendaPorHora;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;

@Service
public class PainelService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final int QTD_ULTIMOS = 8;
    private static final long MINUTOS_IMPRESSAO_TRAVADA = 2L;

    private final PedidoRepository repository;
    private ZoneId fusoPadaria = ZoneId.of("America/Fortaleza");

    public PainelService(PedidoRepository repository) {
        this.repository = repository;
    }

    @Value("${padaria.fuso:America/Fortaleza}")
    public void setFusoPadaria(String fuso) {
        this.fusoPadaria = ZoneId.of(fuso);
    }

    @Transactional(readOnly = true)
    public PainelResponse gerar(LocalDate dia) {
        OffsetDateTime inicio = dia.atStartOfDay(fusoPadaria).toOffsetDateTime();
        OffsetDateTime fimExclusivo = dia.plusDays(1).atStartOfDay(fusoPadaria).toOffsetDateTime();
        List<Pedido> pedidos = repository
                .findByStatusInAndPagoEmGreaterThanEqualAndPagoEmLessThanOrderByPagoEmDesc(
                        StatusPedido.STATUS_PAGOS, inicio, fimExclusivo);

        long errosImpressao = repository.countByStatusAndPagoEmGreaterThanEqualAndPagoEmLessThan(
                StatusPedido.ERRO_IMPRESSAO, inicio, fimExclusivo);
        long travadosImpressao = repository
                .countByStatusAndImpressaoIniciadaEmLessThanAndPagoEmGreaterThanEqualAndPagoEmLessThan(
                        StatusPedido.IMPRIMINDO,
                        OffsetDateTime.now().minusMinutes(MINUTOS_IMPRESSAO_TRAVADA),
                        inicio,
                        fimExclusivo);

        return montar(dia, pedidos, errosImpressao, travadosImpressao);
    }

    PainelResponse montar(LocalDate dia, List<Pedido> pedidos) {
        return montar(dia, pedidos, 0L, 0L);
    }

    PainelResponse montar(LocalDate dia, List<Pedido> pedidos, long errosImpressao, long travadosImpressao) {
        BigDecimal totalPix = BigDecimal.ZERO;
        BigDecimal totalDinheiro = BigDecimal.ZERO;
        int qtdPix = 0;
        int qtdDinheiro = 0;
        TreeMap<Integer, BigDecimal[]> porHoraMap = new TreeMap<>();

        for (Pedido p : pedidos) {
            boolean dinheiro = p.getFormaPagamento() == FormaPagamento.DINHEIRO;
            if (dinheiro) {
                totalDinheiro = totalDinheiro.add(p.getValor());
                qtdDinheiro++;
            } else {
                totalPix = totalPix.add(p.getValor());
                qtdPix++;
            }
            int hora = p.getPagoEm().atZoneSameInstant(fusoPadaria).getHour();
            BigDecimal[] acc = porHoraMap.computeIfAbsent(
                    hora, h -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            int idx = dinheiro ? 1 : 0;
            acc[idx] = acc[idx].add(p.getValor());
        }

        BigDecimal total = totalPix.add(totalDinheiro);
        int atendimentos = pedidos.size();
        BigDecimal ticketMedio = atendimentos == 0
                ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(atendimentos), 2, RoundingMode.HALF_UP);

        List<VendaPorHora> porHora = new ArrayList<>();
        if (!porHoraMap.isEmpty()) {
            int primeira = porHoraMap.firstKey();
            int ultima = porHoraMap.lastKey();
            for (int h = primeira; h <= ultima; h++) {
                BigDecimal[] acc = porHoraMap.getOrDefault(h, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                porHora.add(new VendaPorHora(h, acc[0], acc[1]));
            }
        }

        List<UltimoPagamento> ultimos = pedidos.stream()
                .limit(QTD_ULTIMOS)
                .map(p -> new UltimoPagamento(
                        p.getPagoEm().atZoneSameInstant(fusoPadaria).format(HORA),
                        p.getTxid(),
                        p.getCodigoFicha(),
                        p.getValor(),
                        p.getFormaPagamento(),
                        p.getStatus(),
                        p.getNomePagador()))
                .toList();

        return new PainelResponse(dia, totalPix, totalDinheiro, total, atendimentos,
                qtdPix, qtdDinheiro, ticketMedio, errosImpressao, travadosImpressao, porHora, ultimos);
    }
}