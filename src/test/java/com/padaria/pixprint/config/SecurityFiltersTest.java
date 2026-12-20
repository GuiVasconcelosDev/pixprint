package com.padaria.pixprint.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

class SecurityFiltersTest {

    @Test
    void cabecalhosDeSegurancaSaoAplicados() throws Exception {
        var filtro = new SecurityHeaderFilter();
        var req = new MockHttpServletRequest("GET", "/api/caixa/painel");
        var res = new MockHttpServletResponse();

        filtro.doFilter(req, res, new MockFilterChain());

        assertEquals("nosniff", res.getHeader("X-Content-Type-Options"));
        assertEquals("DENY", res.getHeader("X-Frame-Options"));
        assertEquals("no-store", res.getHeader("Cache-Control"));
        assertNotNull(res.getHeader("Content-Security-Policy"));
        assertNull(res.getHeader("Strict-Transport-Security"), "HSTS só em HTTPS");
    }

    @Test
    void hstsAparecePorTrasDeProxyHttps() throws Exception {
        var filtro = new SecurityHeaderFilter();
        var req = new MockHttpServletRequest("GET", "/api/caixa/painel");
        req.setSecure(true); // preenchido pelo Tomcat em produção com FORWARD_HEADERS=native
        var res = new MockHttpServletResponse();

        filtro.doFilter(req, res, new MockFilterChain());

        assertNotNull(res.getHeader("Strict-Transport-Security"));
    }

    @Test
    void hstsIgnoraXForwardedProtoForjado() throws Exception {
        var filtro = new SecurityHeaderFilter();
        var req = new MockHttpServletRequest("GET", "/api/caixa/painel");
        req.addHeader("X-Forwarded-Proto", "https");
        req.setSecure(false);
        var res = new MockHttpServletResponse();

        filtro.doFilter(req, res, new MockFilterChain());

        assertNull(res.getHeader("Strict-Transport-Security"));
    }

    @Test
    void caminhoSuspeitoRecebe400() throws Exception {
        var filtro = new SecurityHeaderFilter();
        var req = new MockHttpServletRequest("GET", "/api//caixa/painel");
        var res = new MockHttpServletResponse();

        filtro.doFilter(req, res, new MockFilterChain());

        assertEquals(400, res.getStatus());
    }

    @Test
    void corpoGrandeRecebe413() throws Exception {
        var filtro = new BodySizeLimitFilter();
        var req = new MockHttpServletRequest("POST", "/api/caixa/dinheiro");
        req.setContent(new byte[(int) BodySizeLimitFilter.LIMIT_BYTES + 1]);
        var res = new MockHttpServletResponse();

        filtro.doFilter(req, res, new MockFilterChain());

        assertEquals(413, res.getStatus());
    }

    @Test
    void corpoChunkedGrandeRecebe413() throws Exception {
        var filtro = new BodySizeLimitFilter();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/caixa/dinheiro") {
            @Override
            public long getContentLengthLong() {
                return -1L;
            }
        };
        req.setContent(new byte[(int) BodySizeLimitFilter.LIMIT_BYTES + 1]);
        var res = new MockHttpServletResponse();

        filtro.doFilter(req, res, new MockFilterChain());

        assertEquals(413, res.getStatus());
    }

    @Test
    void limiteDeRequisicoesRetorna429DepoisDoLimite() throws Exception {
        var filtro = new RateLimitFilter();
        ReflectionTestUtils.setField(filtro, "limiteWebhook", 3);
        ReflectionTestUtils.setField(filtro, "limiteCaixa", 3);
        ReflectionTestUtils.setField(filtro, "limiteLogin", 3);
        ReflectionTestUtils.setField(filtro, "limiteGeral", 3);

        int ultimoStatus = 0;
        for (int i = 0; i < 4; i++) {
            var req = new MockHttpServletRequest("POST", "/api/webhooks/pix/pix");
            req.setRemoteAddr("203.0.113.9");
            var res = new MockHttpServletResponse();
            filtro.doFilter(req, res, new MockFilterChain());
            ultimoStatus = res.getStatus();
        }

        assertEquals(429, ultimoStatus);
    }

    @Test
    void ipsDiferentesTemContadoresSeparados() throws Exception {
        var filtro = new RateLimitFilter();
        ReflectionTestUtils.setField(filtro, "limiteCaixa", 1);

        var primeira = new MockHttpServletRequest("GET", "/api/caixa/painel");
        primeira.setRemoteAddr("198.51.100.1");
        var resA = new MockHttpServletResponse();
        filtro.doFilter(primeira, resA, new MockFilterChain());

        var outra = new MockHttpServletRequest("GET", "/api/caixa/painel");
        outra.setRemoteAddr("198.51.100.2");
        var resB = new MockHttpServletResponse();
        filtro.doFilter(outra, resB, new MockFilterChain());

        assertEquals(200, resA.getStatus());
        assertEquals(200, resB.getStatus());
    }

    @Test
    void webhookAceitaSegredoNoCaminhoNoHeaderENaQuery() throws Exception {
        var interceptor = new WebhookSecurityInterceptor();
        ReflectionTestUtils.setField(interceptor, "webhookSecret", "segredo123");

        var porCaminho = new MockHttpServletRequest("POST", "/api/webhooks/pix/segredo123/pix");
        assertTrue(interceptor.preHandle(porCaminho, new MockHttpServletResponse(), new Object()));

        var porHeader = new MockHttpServletRequest("POST", "/api/webhooks/pix/pix");
        porHeader.addHeader("X-Webhook-Token", "segredo123");
        assertTrue(interceptor.preHandle(porHeader, new MockHttpServletResponse(), new Object()));

        var porQuery = new MockHttpServletRequest("POST", "/api/webhooks/pix/pix");
        porQuery.setParameter("token", "segredo123");
        assertTrue(interceptor.preHandle(porQuery, new MockHttpServletResponse(), new Object()));
    }

    @Test
    void webhookRecusaSegredoErradoOuAusente() throws Exception {
        var interceptor = new WebhookSecurityInterceptor();
        ReflectionTestUtils.setField(interceptor, "webhookSecret", "segredo123");

        var errado = new MockHttpServletRequest("POST", "/api/webhooks/pix/outro/pix");
        var resErrado = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(errado, resErrado, new Object()));
        assertEquals(401, resErrado.getStatus());

        var ausente = new MockHttpServletRequest("POST", "/api/webhooks/pix/pix");
        var resAusente = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(ausente, resAusente, new Object()));
        assertEquals(401, resAusente.getStatus());
    }
}