package com.padaria.pixprint.controller;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.AlterarAtivoUsuarioRequest;
import com.padaria.pixprint.dto.AlterarSenhaUsuarioRequest;
import com.padaria.pixprint.dto.CriarUsuarioRequest;
import com.padaria.pixprint.dto.UsuarioCaixaResponse;
import com.padaria.pixprint.model.UsuarioCaixa;
import com.padaria.pixprint.service.UsuarioCaixaService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/caixa/usuarios")
public class UsuarioCaixaController {

    private final UsuarioCaixaService usuarioService;
    private final CaixaAuthController authController;
    private final AuditoriaService auditoria;

    public UsuarioCaixaController(
            UsuarioCaixaService usuarioService,
            CaixaAuthController authController,
            AuditoriaService auditoria) {
        this.usuarioService = usuarioService;
        this.authController = authController;
        this.auditoria = auditoria;
    }

    @GetMapping
    public ResponseEntity<List<UsuarioCaixaResponse>> listar() {
        List<UsuarioCaixaResponse> usuarios = usuarioService.listar().stream()
                .map(UsuarioCaixaResponse::de)
                .toList();
        return ResponseEntity.ok(usuarios);
    }

    @PostMapping
    public ResponseEntity<?> criar(
            @RequestBody @Valid CriarUsuarioRequest body,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {
        try {
            UsuarioCaixa criado = usuarioService.criar(body.usuario(), body.senha(), body.perfil());
            auditoria.registrar(
                    operador(token),
                    "USUARIO_CRIADO",
                    criado.getUsuario(),
                    "perfil=" + criado.getPerfil().name(),
                    request.getRemoteAddr());
            return ResponseEntity.status(HttpStatus.CREATED).body(UsuarioCaixaResponse.de(criado));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("erro", e.getMessage()));
        } catch (IllegalStateException | DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Já existe um usuário com esse login."));
        }
    }

    @PatchMapping("/{id}/ativo")
    public ResponseEntity<?> alterarAtivo(
            @PathVariable UUID id,
            @RequestBody @Valid AlterarAtivoUsuarioRequest body,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {
        String operadorAtual = operador(token);
        try {
            UsuarioCaixa atualizado = usuarioService.alterarAtivo(id, body.ativo(), operadorAtual);
            if (!atualizado.isAtivo()) {
                authController.encerrarSessoesDoUsuario(atualizado.getUsuario());
            }
            auditoria.registrar(
                    operadorAtual,
                    atualizado.isAtivo() ? "USUARIO_ATIVADO" : "USUARIO_DESATIVADO",
                    atualizado.getUsuario(),
                    null,
                    request.getRemoteAddr());
            return ResponseEntity.ok(UsuarioCaixaResponse.de(atualizado));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("erro", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("erro", e.getMessage()));
        }
    }

    @PutMapping("/{id}/senha")
    public ResponseEntity<?> alterarSenha(
            @PathVariable UUID id,
            @RequestBody @Valid AlterarSenhaUsuarioRequest body,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {
        try {
            UsuarioCaixa atualizado = usuarioService.alterarSenha(id, body.novaSenha());
            // Derruba sessões ativas para forçar novo login com a senha atualizada
            authController.encerrarSessoesDoUsuario(atualizado.getUsuario());
            auditoria.registrar(
                    operador(token),
                    "USUARIO_SENHA_ALTERADA",
                    atualizado.getUsuario(),
                    null,
                    request.getRemoteAddr());
            return ResponseEntity.ok(Map.of("mensagem", "Senha alterada com sucesso."));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("erro", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("erro", e.getMessage()));
        }
    }

    private String operador(String token) {
        String u = authController.getUsuarioDaSessao(token);
        return u != null ? u : "desconhecido";
    }
}