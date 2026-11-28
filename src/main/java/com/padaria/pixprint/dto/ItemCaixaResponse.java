package com.padaria.pixprint.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.padaria.pixprint.model.StatusPedido;

public record ItemCaixaResponse(
        UUID id,
        String txid,
        String codigoFicha,
        BigDecimal valor,
        StatusPedido status,
        OffsetDateTime pagoEm,
        OffsetDateTime impressoEm
) {

}
