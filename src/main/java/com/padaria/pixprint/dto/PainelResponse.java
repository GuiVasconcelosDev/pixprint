package com.padaria.pixprint.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.StatusPedido;

public record PainelResponse(
        LocalDate data,
        BigDecimal totalPix,
        BigDecimal totalDinheiro,
        BigDecimal total,
        int atendimentos,
        int atendimentosPix,
        int atendimentosDinheiro,
        BigDecimal ticketMedio,
        long errosImpressao,
        long travadosImpressao,
        List<VendaPorHora> porHora,
        List<UltimoPagamento> ultimos
) {
    public record VendaPorHora(int hora, BigDecimal pix, BigDecimal dinheiro) {}

    public record UltimoPagamento(
            String hora,
            String txid,
            String codigoFicha,
            BigDecimal valor,
            FormaPagamento forma,
            StatusPedido status,
            String nomePagador
    ) {}
}