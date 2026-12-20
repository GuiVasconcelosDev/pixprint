package com.padaria.pixprint.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank @Size(max = 100) String usuario,
    @NotBlank @Size(max = 200) String senha
) {

}
