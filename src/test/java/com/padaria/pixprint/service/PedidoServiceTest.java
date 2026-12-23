package com.padaria.pixprint.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.padaria.pixprint.dto.PixWebHookPayload.PixItem;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;

class PedidoServiceTest {

    private final PedidoRepository repo = mock(PedidoRepository.class);
    private final ImpressaoService impressao = mock(ImpressaoService.class);
    private final TransactionTemplate txTemplate = criarTxTemplate();
    private final PedidoService service = new PedidoService(repo, impressao, null, txTemplate);

    private static TransactionTemplate criarTxTemplate() {
        return new TransactionTemplate(new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        });
    }

    private PixItem item(String e2e, String txid, String valor) {
        return new PixItem(e2e, txid, valor, OffsetDateTime.parse("2026-11-28T10:00:00Z"), "teste");
    }

    private Pedido ultimoSalvo() {
        ArgumentCaptor<Pedido> c = ArgumentCaptor.forClass(Pedido.class);
        verify(repo, atLeastOnce()).save(c.capture());
        return c.getValue();
    }

    @Test
    void qrFixoSemTxidCriaPedidoEImprime() throws IllegalAccessException {
        when(repo.saveAndFlush(any(Pedido.class))).thenAnswer(i -> i.getArgument(0));
        when(repo.save(any(Pedido.class))).thenAnswer(i -> i.getArgument(0));

        service.processarPixRecebido(item("E0001ABCDEFGH", null, "18.50"));

        verify(impressao).imprimirFichaPao(any(Pedido.class), eq(false));
        Pedido p = ultimoSalvo();
        assertEquals(StatusPedido.IMPRESSO, p.getStatus());
        assertNotNull(p.getImpressoEm());
        assertNotNull(p.getPagoEm());
        assertEquals("ABCDEFGH", p.getCodigoFicha());
    }

    @Test
    void pixDuplicadoNaoImprimeDeNovo() throws IllegalAccessException {
        when(repo.existsByEndToEndId("E1")).thenReturn(true);

        service.processarPixRecebido(item("E1", null, "10.00"));

        verify(impressao, never()).imprimirFichaPao(any(Pedido.class), anyBoolean());
        verify(repo, never()).saveAndFlush(any(Pedido.class));
        verify(repo, never()).save(any(Pedido.class));
    }

    @Test
    void falhaDeImpressaoMantemPagamentoComoErroDeImpressao() throws IllegalAccessException {
        when(repo.saveAndFlush(any(Pedido.class))).thenAnswer(i -> i.getArgument(0));
        when(repo.save(any(Pedido.class))).thenAnswer(i -> i.getArgument(0));
        doThrow(new RuntimeException("sem papel")).when(impressao).imprimirFichaPao(any(Pedido.class), eq(false));

        service.processarPixRecebido(item("E2", null, "5.00"));

        assertEquals(StatusPedido.ERRO_IMPRESSAO, ultimoSalvo().getStatus());
    }

    @Test
    void dadosInvalidosLancamIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item(null, null, "5.00")));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E3", null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E4", null, "abc")));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E5", null, "0")));
    }

    @Test
    void vendaEmDinheiroGeraFichaEImprime() {
        when(repo.saveAndFlush(any(Pedido.class))).thenAnswer(i -> i.getArgument(0));
        when(repo.save(any(Pedido.class))).thenAnswer(i -> i.getArgument(0));

        Pedido p = service.registrarVendaDinheiro(new BigDecimal("12.5"));

        verify(impressao).imprimirFichaPao(any(Pedido.class), eq(false));
        assertEquals(FormaPagamento.DINHEIRO, p.getFormaPagamento());
        assertEquals(StatusPedido.IMPRESSO, p.getStatus());
        assertEquals("12.50", p.getValor().toPlainString());
        assertTrue(p.getTxid().startsWith("DIN"));
        assertNotNull(p.getPagoEm());
        assertNotNull(p.getImpressoEm());
    }

    @Test
    void vendaEmDinheiroComValorInvalidoLancaErro() {
        assertThrows(IllegalArgumentException.class, () -> service.registrarVendaDinheiro(null));
        assertThrows(IllegalArgumentException.class, () -> service.registrarVendaDinheiro(BigDecimal.ZERO));
    }

    @Test
    void identificadoresEValorMalFormadosSaoRecusados() {
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E 1; DROP", null, "5.00")));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E6", "tx id!", "5.00")));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E7", null, "1e9")));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E8", null, "-5.00")));
        assertThrows(IllegalArgumentException.class, () -> service.processarPixRecebido(item("E9", null, "5.001")));
    }

    @Test
    void valorDivergenteEmPedidoPendenteLancaErroENaoImprime() {
        Pedido pendente = new Pedido();
        pendente.setTxid("TX100");
        pendente.setValor(new BigDecimal("20.00"));
        pendente.setStatus(StatusPedido.PENDENTE);
        ReflectionTestUtils.setField(pendente, "id", java.util.UUID.randomUUID());

        when(repo.findByTxid("TX100")).thenReturn(java.util.Optional.of(pendente));

        assertThrows(IllegalArgumentException.class,
                () -> service.processarPixRecebido(item("E100", "TX100", "15.00")));
        verify(impressao, never()).imprimirFichaPao(any(Pedido.class), anyBoolean());
    }

    @Test
    void vendaEmDinheiroComMesmaIdempotencyKeyNaoReimprime() {
        Pedido existente = new Pedido();
        existente.setTxid("DIN_EXISTENTE");
        existente.setValor(new BigDecimal("12.50"));
        existente.setFormaPagamento(FormaPagamento.DINHEIRO);
        existente.setStatus(StatusPedido.IMPRESSO);

        when(repo.findByChaveIdempotencia("req-123")).thenReturn(java.util.Optional.of(existente));

        var resultado = service.registrarVendaDinheiroComIdempotencia(new BigDecimal("12.50"), "req-123");

        assertTrue(resultado.reutilizada());
        assertEquals("DIN_EXISTENTE", resultado.pedido().getTxid());
        verify(impressao, never()).imprimirFichaPao(any(Pedido.class), anyBoolean());
        assertThrows(IllegalStateException.class,
                () -> service.registrarVendaDinheiroComIdempotencia(new BigDecimal("99.00"), "req-123"));
    }
}