package com.padaria.pixprint.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class WebhookSecurityInterceptor implements HandlerInterceptor {

    @Value("${pix.webhook-secret:}")
    private String webhookSecret;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String tokenRecebido = request.getHeader("X-Webhook-Token");
        if (tokenRecebido == null || tokenRecebido.isBlank()) {
            tokenRecebido = tokenDoCaminho(request);
        }
        if (tokenRecebido == null || tokenRecebido.isBlank()) {
            tokenRecebido = request.getParameter("token");
        }

        if (tokenRecebido == null || !tokenValido(tokenRecebido)) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"erro\":\"Webhook não autorizado.\"}");
            return false;
        }

        return true;
    }

    private String tokenDoCaminho(HttpServletRequest request) {
        String[] partes = SecurityHeaderFilter.caminhoRelativo(request).split("/");
        if (partes.length == 6
                && "api".equals(partes[1])
                && "webhooks".equals(partes[2])
                && "pix".equals(partes[3])
                && "pix".equals(partes[5])) {
            return partes[4];
        }
        return null;
    }

    private boolean tokenValido(String tokenRecebido) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                webhookSecret.getBytes(StandardCharsets.UTF_8),
                tokenRecebido.getBytes(StandardCharsets.UTF_8)
        );
    }
}