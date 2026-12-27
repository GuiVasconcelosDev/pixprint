package com.padaria.pixprint.dto;

import jakarta.validation.constraints.NotNull;

public record AlterarAtivoUsuarioRequest(
        @NotNull(message = "Informe o status ativo.")
        Boolean ativo
) {}