package com.padaria.pixprint.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class WebhookSecurityInterceptor implements HandlerInterceptor {

    @Value("${pix.webhook-secret}")
    private String webhookSecret;

   @Override
   public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
    String tokenRecebido = request.getHeader("X-webhook-Token");
    if (tokenRecebido == null || tokenRecebido.isBlank()) {
        tokenRecebido = tokenDoCaminho(request);
    }
    if (tokenRecebido == null || tokenRecebido.isBlank()) {
        tokenRecebido = request.getParameter("token");
    }

    if (tokenRecebido == null || !tokenValido(tokenRecebido)) {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"Webhook nao autorizado\"}");
        return false;
    }

    return true;
   }

   private String tokenDoCaminho(HttpServletRequest request) {
    String[] partes = request.getRequestURI().split("/");
    if (partes.length == 6 && "pix".equals(partes[5])) {
        return partes[4];
    }
    return null;
   }

   private boolean tokenValido(String tokenRecebido) {
    return MessageDigest.isEqual(
        webhookSecret.getBytes(StandardCharsets.UTF_8),
        tokenRecebido.getBytes(StandardCharsets.UTF_8)
    );
   }
}