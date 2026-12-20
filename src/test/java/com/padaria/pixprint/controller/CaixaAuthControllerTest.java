package com.padaria.pixprint.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.LoginRequest;

class CaixaAuthControllerTest {

    private CaixaAuthController novo() {
        var c = new CaixaAuthController(mock(AuditoriaService.class));
        ReflectionTestUtils.setField(c, "usuarioEsperado", "gerente");
        ReflectionTestUtils.setField(c, "senhaEsperada", "S3nha-Forte-Para-Teste");
        return c;
    }

    private MockHttpServletRequest requisicao(String ip) {
        var r = new MockHttpServletRequest("POST", "/api/caixa/login");
        r.setRemoteAddr(ip);
        return r;
    }

    @Test
    void loginCorretoGeraTokenValido() {
        var c = novo();

        ResponseEntity<?> resp = c.login(new LoginRequest("gerente", "S3nha-Forte-Para-Teste"), requisicao("10.0.0.1"));

        assertEquals(200, resp.getStatusCode().value());
        String token = (String) ((Map<?, ?>) resp.getBody()).get("token");
        assertTrue(c.isSessaoValida(token));
        assertEquals("gerente", c.getUsuarioDaSessao(token));
    }

    @Test
    void senhaErradaRetorna401() {
        var c = novo();

        ResponseEntity<?> resp = c.login(new LoginRequest("gerente", "errada"), requisicao("10.0.0.2"));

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
            c.login(new LoginRequest("gerente", "errada"), requisicao("10.0.0.4"));
        }

        // Mesmo com a senha certa, o bloqueio vale.
        ResponseEntity<?> resp = c.login(new LoginRequest("gerente", "S3nha-Forte-Para-Teste"), requisicao("10.0.0.4"));

        assertEquals(429, resp.getStatusCode().value());
    }

    @Test
    void bloqueioDeUmIpNaoAfetaOutro() {
        var c = novo();
        for (int i = 0; i < 5; i++) {
            c.login(new LoginRequest("gerente", "errada"), requisicao("10.0.0.5"));
        }

        ResponseEntity<?> resp = c.login(new LoginRequest("gerente", "S3nha-Forte-Para-Teste"), requisicao("10.0.0.6"));

        assertEquals(200, resp.getStatusCode().value());
    }

    @Test
    void logoutEncerraASessao() {
        var c = novo();
        ResponseEntity<?> login = c.login(new LoginRequest("gerente", "S3nha-Forte-Para-Teste"), requisicao("10.0.0.7"));
        String token = (String) ((Map<?, ?>) login.getBody()).get("token");

        c.logout(token, requisicao("10.0.0.7"));

        assertFalse(c.isSessaoValida(token));
    }

    @Test
    void semSenhaConfiguradaNinguemEntra() {
        var c = new CaixaAuthController(mock(AuditoriaService.class));
        ReflectionTestUtils.setField(c, "usuarioEsperado", "gerente");
        ReflectionTestUtils.setField(c, "senhaEsperada", "");

        ResponseEntity<?> resp = c.login(new LoginRequest("gerente", ""), requisicao("10.0.0.8"));

        assertEquals(401, resp.getStatusCode().value());
    }
}