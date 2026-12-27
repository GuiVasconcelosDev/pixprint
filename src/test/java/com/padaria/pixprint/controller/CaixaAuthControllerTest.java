package com.padaria.pixprint.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.LoginRequest;
import com.padaria.pixprint.model.PerfilCaixa;
import com.padaria.pixprint.model.UsuarioCaixa;
import com.padaria.pixprint.service.UsuarioCaixaService;

class CaixaAuthControllerTest {

    private UsuarioCaixaService mockService() {
        UsuarioCaixaService s = mock(UsuarioCaixaService.class);
        when(s.autenticar("dono", "SenhaForteDono"))
                .thenReturn(Optional.of(new UsuarioCaixa("dono", "hash", PerfilCaixa.DONO)));
        when(s.autenticar("joao", "SenhaForteJoao"))
                .thenReturn(Optional.of(new UsuarioCaixa("joao", "hash", PerfilCaixa.OPERADOR)));
        when(s.existeUsuario("dono")).thenReturn(true);
        when(s.existeUsuario("joao")).thenReturn(true);
        return s;
    }

    private CaixaAuthController novo() {
        return new CaixaAuthController(mock(AuditoriaService.class), mockService());
    }

    private MockHttpServletRequest requisicao(String ip) {
        var r = new MockHttpServletRequest("POST", "/api/caixa/login");
        r.setRemoteAddr(ip);
        return r;
    }

    @Test
    void loginCorretoComoDonoGeraSessaoCurtaComPerfil() {
        var c = novo();

        ResponseEntity<?> resp = c.login(new LoginRequest("Dono", "SenhaForteDono"), requisicao("10.0.0.1"));

        assertEquals(200, resp.getStatusCode().value());
        Map<?, ?> body = (Map<?, ?>) resp.getBody();
        String token = (String) body.get("token");
        assertEquals("dono", body.get("usuario"));
        assertEquals("DONO", body.get("perfil"));
        assertEquals(PerfilCaixa.DONO, c.getPerfilDaSessao(token));
        long minutos = Duration.between(Instant.now(), c.getSessao(token).expiraEm()).toMinutes();
        assertTrue(minutos >= 28 && minutos <= 31);
    }

    @Test
    void loginCorretoComoOperadorGeraSessaoDeDozeHoras() {
        var c = novo();

        ResponseEntity<?> resp = c.login(new LoginRequest("  JOAO ", "SenhaForteJoao"), requisicao("10.0.0.9"));

        assertEquals(200, resp.getStatusCode().value());
        String token = (String) ((Map<?, ?>) resp.getBody()).get("token");
        assertEquals("joao", c.getUsuarioDaSessao(token));
        assertEquals(PerfilCaixa.OPERADOR, c.getPerfilDaSessao(token));
        long horas = Duration.between(Instant.now(), c.getSessao(token).expiraEm()).toHours();
        assertTrue(horas >= 11 && horas <= 12);
    }

    @Test
    void senhaErradaRetorna401() {
        var c = novo();

        ResponseEntity<?> resp = c.login(new LoginRequest("joao", "errada"), requisicao("10.0.0.2"));

        assertEquals(401, resp.getStatusCode().value());
    }

    @Test
    void camposNulosNaoGeramErro500() {
        var c = novo();

        ResponseEntity<?> resp = c.login(new LoginRequest(null, null), requisicao("10.0.0.3"));

        assertEquals(401, resp.getStatusCode().value());
    }

    @Test
    void depoisDeCincoFalhasOIpFicaBloqueado() {
        var c = novo();
        for (int i = 0; i < 5; i++) {
            c.login(new LoginRequest("joao", "errada"), requisicao("10.0.0.4"));
        }

        ResponseEntity<?> resp = c.login(new LoginRequest("joao", "SenhaForteJoao"), requisicao("10.0.0.4"));

        assertEquals(429, resp.getStatusCode().value());
    }

    @Test
    void bloqueioDeUmIpNaoAfetaOutro() {
        var c = novo();
        for (int i = 0; i < 5; i++) {
            c.login(new LoginRequest("joao", "errada"), requisicao("10.0.0.5"));
        }

        ResponseEntity<?> resp = c.login(new LoginRequest("joao", "SenhaForteJoao"), requisicao("10.0.0.6"));

        assertEquals(200, resp.getStatusCode().value());
    }

    @Test
    void logoutEncerraASessao() {
        var c = novo();
        ResponseEntity<?> login = c.login(new LoginRequest("joao", "SenhaForteJoao"), requisicao("10.0.0.7"));
        String token = (String) ((Map<?, ?>) login.getBody()).get("token");

        c.logout(token, requisicao("10.0.0.7"));

        assertFalse(c.isSessaoValida(token));
    }

    @Test
    void encerrarSessoesRemoveApenasOUsuarioAlvo() {
        var c = novo();
        String tokJoao = (String) ((Map<?, ?>) c.login(
                new LoginRequest("joao", "SenhaForteJoao"), requisicao("10.0.0.10")).getBody()).get("token");
        String tokDono = (String) ((Map<?, ?>) c.login(
                new LoginRequest("dono", "SenhaForteDono"), requisicao("10.0.0.11")).getBody()).get("token");

        c.encerrarSessoesDoUsuario("joao");

        assertFalse(c.isSessaoValida(tokJoao));
        assertTrue(c.isSessaoValida(tokDono));
    }
}