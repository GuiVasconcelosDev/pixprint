package com.padaria.pixprint.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public record CriarPedidoRequest(
    @NotNull(message = "O valor é obrigatório")
    @DecimalMin(value = "0.50", message = "Valor mínimo de R$ 0,50")
    BigDecimal valor
) {}
