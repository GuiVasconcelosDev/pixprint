package com.padaria.pixprint.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelarPedidoRequest(
        @NotBlank(message = "Informe o motivo do cancelamento.")
        @Size(min = 3, max = 255, message = "Motivo deve ter entre 3 e 255 caracteres.")
        String motivo
) {}