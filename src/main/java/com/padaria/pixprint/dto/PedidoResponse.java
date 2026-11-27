package com.padaria.pixprint.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.padaria.pixprint.model.StatusPedido;

public record PedidoResponse(
    UUID id,
    BigDecimal valor,
    String txid,
    String qrCodeCopiaECola,
    StatusPedido status
) {}
