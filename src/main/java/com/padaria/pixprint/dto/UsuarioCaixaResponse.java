package com.padaria.pixprint.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.padaria.pixprint.model.PerfilCaixa;
import com.padaria.pixprint.model.UsuarioCaixa;

public record UsuarioCaixaResponse(
        UUID id,
        String usuario,
        PerfilCaixa perfil,
        boolean ativo,
        OffsetDateTime criadoEm
) {
    public static UsuarioCaixaResponse de(UsuarioCaixa u) {
        return new UsuarioCaixaResponse(u.getId(), u.getUsuario(), u.getPerfil(), u.isAtivo(), u.getCriadoEm());
    }
}