package com.padaria.pixprint.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.padaria.pixprint.service.UsuarioCaixaService;

@Component
public class UsuarioCaixaBootstrap implements ApplicationRunner {

    private final UsuarioCaixaService usuarioService;

    @Value("${caixa.usuario:}")
    private String usuarioInicial;

    @Value("${caixa.senha:}")
    private String senhaInicial;

    public UsuarioCaixaBootstrap(UsuarioCaixaService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @Override
    public void run(ApplicationArguments args) {
        usuarioService.criarInicialSeVazio(usuarioInicial, senhaInicial);
    }
}