package com.padaria.pixprint.dto;

import com.padaria.pixprint.model.PerfilCaixa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CriarUsuarioRequest(
        @NotBlank(message = "Informe o usuário.")
        @Size(min = 3, max = 50, message = "Usuário deve ter entre 3 e 50 caracteres.")
        String usuario,

        @NotBlank(message = "Informe a senha.")
        @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres.")
        String senha,

        @NotNull(message = "Informe o perfil.")
        PerfilCaixa perfil
) {}