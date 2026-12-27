package com.padaria.pixprint.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.StatusPedido;

public record FilaCaixaResponse(
        LocalDate data,
        long errosImpressao,
        long travadosImpressao,
        List<ItemFila> fichas
) {
    public record ItemFila(
            String txid,
            String codigoFicha,
            BigDecimal valor,
            FormaPagamento formaPagamento,
            StatusPedido status,
            String nomePagador,
            OffsetDateTime pagoEm,
            OffsetDateTime impressoEm
    ) {}
}