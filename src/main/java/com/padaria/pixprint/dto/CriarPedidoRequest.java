package com.padaria.pixprint.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record CriarPedidoRequest(
        @NotNull(message = "O valor é obrigatório")
        @DecimalMin(value = "0.50", message = "Valor mínimo de R$ 0,50")
        @DecimalMax(value = "50000.00", message = "Valor acima do limite permitido")
        @Digits(integer = 10, fraction = 2, message = "Use no máximo 2 casas decimais")
        BigDecimal valor
) {}