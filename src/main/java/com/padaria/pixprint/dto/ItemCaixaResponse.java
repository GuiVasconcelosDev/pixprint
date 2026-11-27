package com.padaria.pixprint.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import com.padaria.pixprint.model.StatusPedido;

public record ItemCaixaResponse(
        UUID id,
        String txid,
        BigDecimal valor,
        StatusPedido status,
        LocalDateTime pagoEm,
        LocalDateTime impressoEm
) {

}
