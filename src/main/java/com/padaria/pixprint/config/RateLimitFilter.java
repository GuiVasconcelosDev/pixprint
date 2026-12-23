package com.padaria.pixprint.config;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long JANELA_MS = 60_000L;
    private static final int MAX_CHAVES = 10_000;

    private static final class Contador {
        final long janela;
        final AtomicInteger n = new AtomicInteger();

        Contador(long janela) {
            this.janela = janela;
        }
    }

    @Value("${seguranca.limite.webhook-por-minuto:120}")
    private int limiteWebhook;

    @Value("${seguranca.limite.caixa-por-minuto:300}")
    private int limiteCaixa;

    @Value("${seguranca.limite.login-por-minuto:20}")
    private int limiteLogin;

    @Value("${seguranca.limite.geral-por-minuto:600}")
    private int limiteGeral;

    private final ConcurrentHashMap<String, Contador> contadores = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = SecurityHeaderFilter.caminhoRelativo(request);
        return !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String path = SecurityHeaderFilter.caminhoRelativo(request);
        String grupo;
        int limite;
        if (path.startsWith("/api/webhooks/")) {
            grupo = "webhook";
            limite = limiteWebhook;
        } else if (path.equals("/api/caixa/login") || path.equals("/api/caixa/login/")) {
            grupo = "login";
            limite = limiteLogin;
        } else if (path.equals("/api/caixa") || path.startsWith("/api/caixa/")) {
            grupo = "caixa";
            limite = limiteCaixa;
        } else {
            grupo = "geral";
            limite = limiteGeral;
        }

        if (!permitir(grupo + "|" + request.getRemoteAddr(), limite)) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"erro\":\"Muitas requisições. Tente novamente em instantes.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean permitir(String chave, int limite) {
        if (!contadores.containsKey(chave) && contadores.size() >= MAX_CHAVES) {
            limparAntigos();
            if (contadores.size() >= MAX_CHAVES) {
                return false;
            }
        }
        long janela = System.currentTimeMillis() / JANELA_MS;
        Contador c = contadores.compute(chave,
                (k, atual) -> (atual == null || atual.janela != janela) ? new Contador(janela) : atual);
        return c.n.incrementAndGet() <= limite;
    }

    @Scheduled(fixedDelay = 120_000)
    public void limparAntigos() {
        long janela = System.currentTimeMillis() / JANELA_MS;
        contadores.values().removeIf(c -> c.janela < janela - 1);
    }
}