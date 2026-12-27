package com.padaria.pixprint.config;

import java.io.IOException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.padaria.pixprint.controller.CaixaAuthController;
import com.padaria.pixprint.controller.CaixaAuthController.SessaoAtiva;
import com.padaria.pixprint.model.PerfilCaixa;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class CaixaTokenFilter extends OncePerRequestFilter {

    private final CaixaAuthController authController;

    public CaixaTokenFilter(CaixaAuthController authController) {
        this.authController = authController;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = SecurityHeaderFilter.caminhoRelativo(request);
        boolean rotaCaixa = path.equals("/api/caixa") || path.startsWith("/api/caixa/");
        boolean rotaPublica = path.equals("/api/caixa/login")
                || path.equals("/api/caixa/login/")
                || path.equals("/api/caixa/logout")
                || path.equals("/api/caixa/logout/");
        return !rotaCaixa || rotaPublica;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String token = request.getHeader("X-Caixa-Token");
        SessaoAtiva sessao = authController.getSessao(token);

        if (sessao == null) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"erro\":\"Sessão expirada ou não autenticada.\"}");
            return;
        }

        String path = SecurityHeaderFilter.caminhoRelativo(request);
        if (requerDono(path) && sessao.perfil() != PerfilCaixa.DONO) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"erro\":\"Acesso restrito ao dono.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean requerDono(String path) {
        return path.equals("/api/caixa/painel")
                || path.startsWith("/api/caixa/painel/")
                || path.equals("/api/caixa/fechamento")
                || path.startsWith("/api/caixa/fechamento/")
                || path.startsWith("/api/caixa/cancelar/")
                || path.equals("/api/caixa/usuarios")
                || path.startsWith("/api/caixa/usuarios/");
    }
}