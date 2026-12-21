package com.padaria.pixprint.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.padaria.pixprint.dto.PainelResponse;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;

class PainelServiceTest {

    private final PainelService service = new PainelService(mock(PedidoRepository.class));
    private static final LocalDate DIA = LocalDate.of(2026, 11, 28);

    private Pedido pedido(String valor, FormaPagamento forma, String horarioUtc) {
        Pedido p = new Pedido();
        p.setValor(new BigDecimal(valor));
        p.setFormaPagamento(forma);
        p.setStatus(StatusPedido.IMPRESSO);
        p.setTxid("TX" + valor + horarioUtc);
        p.setPagoEm(OffsetDateTime.parse(horarioUtc));
        return p;
    }

    @Test
    void somaPixDinheiroETicketMedio() {
        List<Pedido> pedidos = List.of(
                pedido("10.00", FormaPagamento.PIX, "2026-11-28T11:30:00Z"),
                pedido("20.00", FormaPagamento.PIX, "2026-11-28T11:10:00Z"),
                pedido("5.00", FormaPagamento.DINHEIRO, "2026-11-28T11:05:00Z"));

        PainelResponse r = service.montar(DIA, pedidos);

        assertEquals(0, new BigDecimal("30.00").compareTo(r.totalPix()));
        assertEquals(0, new BigDecimal("5.00").compareTo(r.totalDinheiro()));
        assertEquals(0, new BigDecimal("35.00").compareTo(r.total()));
        assertEquals(3, r.atendimentos());
        assertEquals(2, r.atendimentosPix());
        assertEquals(1, r.atendimentosDinheiro());
        assertEquals(0, new BigDecimal("11.67").compareTo(r.ticketMedio()));
    }

    @Test
    void preencheHorasSemVendaNoGrafico() {
        List<Pedido> pedidos = List.of(
                pedido("10.00", FormaPagamento.PIX, "2026-11-28T13:20:00Z"),     // 10h
                pedido("8.00", FormaPagamento.DINHEIRO, "2026-11-28T11:10:00Z")); // 08h

        PainelResponse r = service.montar(DIA, pedidos);

        assertEquals(3, r.porHora().size());
        assertEquals(8, r.porHora().get(0).hora());
        assertEquals(9, r.porHora().get(1).hora());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.porHora().get(1).pix()));
        assertEquals(10, r.porHora().get(2).hora());
    }

    @Test
    void diaSemVendasRetornaVazio() {
        PainelResponse r = service.montar(DIA, List.of());

        assertEquals(0, r.atendimentos());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.ticketMedio()));
        assertTrue(r.porHora().isEmpty());
        assertTrue(r.ultimos().isEmpty());
    }

    @Test
    void ultimosIncluiNomePagadorQuandoPresente() {
        Pedido pix = pedido("18.50", FormaPagamento.PIX, "2026-11-28T14:00:00Z");
        pix.setNomePagador("MARIA S.");
        Pedido dinheiro = pedido("10.00", FormaPagamento.DINHEIRO, "2026-11-28T13:00:00Z");

        PainelResponse r = service.montar(DIA, List.of(pix, dinheiro));

        assertEquals("MARIA S.", r.ultimos().get(0).nomePagador());
        assertNull(r.ultimos().get(1).nomePagador());
    }
}