package com.padaria.pixprint.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.padaria.pixprint.model.PerfilCaixa;
import com.padaria.pixprint.model.UsuarioCaixa;
import com.padaria.pixprint.repository.UsuarioCaixaRepository;

@Service
public class UsuarioCaixaService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioCaixaService.class);
    private static final Pattern PADRAO_USUARIO = Pattern.compile("^[a-z0-9._-]{3,50}$");
    private static final int SENHA_MIN = 8;
    private static final int SENHA_MAX_BYTES_BCRYPT = 72;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    // Hash descartável para igualar o tempo de resposta quando o usuário não existe ou está inativo
    private final String hashSimulado = passwordEncoder.encode(UUID.randomUUID().toString());
    private final UsuarioCaixaRepository repository;

    public UsuarioCaixaService(UsuarioCaixaRepository repository) {
        this.repository = repository;
    }

    public static String normalizarUsuario(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public Optional<UsuarioCaixa> autenticar(String usuarioRaw, String senha) {
        String usuario = normalizarUsuario(usuarioRaw);
        if (usuario.isEmpty() || senha == null || senha.isBlank() || !dentroDoLimiteBcrypt(senha)) {
            passwordEncoder.matches("invalida", hashSimulado);
            return Optional.empty();
        }

        Optional<UsuarioCaixa> encontrado = repository.findByUsuario(usuario);
        if (encontrado.isEmpty() || !encontrado.get().isAtivo()) {
            passwordEncoder.matches(senha, hashSimulado);
            return Optional.empty();
        }

        UsuarioCaixa u = encontrado.get();
        return passwordEncoder.matches(senha, u.getSenhaHash()) ? Optional.of(u) : Optional.empty();
    }

    @Transactional(readOnly = true)
    public boolean existeUsuario(String usuarioRaw) {
        String usuario = normalizarUsuario(usuarioRaw);
        return !usuario.isEmpty() && repository.existsByUsuario(usuario);
    }

    @Transactional(readOnly = true)
    public List<UsuarioCaixa> listar() {
        return repository.findAllByOrderByUsuarioAsc();
    }

    @Transactional
    public UsuarioCaixa criar(String usuarioRaw, String senha, PerfilCaixa perfil) {
        String usuario = normalizarUsuario(usuarioRaw);
        if (!PADRAO_USUARIO.matcher(usuario).matches()) {
            throw new IllegalArgumentException("Usuário deve ter de 3 a 50 caracteres (letras, números, '.', '_' ou '-').");
        }
        validarSenha(senha);
        if (perfil == null) {
            throw new IllegalArgumentException("Perfil inválido.");
        }
        if (repository.existsByUsuario(usuario)) {
            throw new IllegalStateException("Já existe um usuário com esse login.");
        }

        String hash = passwordEncoder.encode(senha);
        return repository.saveAndFlush(new UsuarioCaixa(usuario, hash, perfil));
    }

    @Transactional
    public UsuarioCaixa alterarAtivo(UUID id, boolean ativo, String operadorAtual) {
        UsuarioCaixa alvo = repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Usuário não encontrado."));

        if (!ativo) {
            if (alvo.getUsuario().equals(normalizarUsuario(operadorAtual))) {
                throw new IllegalStateException("Você não pode desativar o próprio usuário.");
            }
            if (alvo.getPerfil() == PerfilCaixa.DONO
                    && alvo.isAtivo()
                    && repository.countByPerfilAndAtivoTrue(PerfilCaixa.DONO) <= 1) {
                throw new IllegalStateException("Não é possível desativar o único dono ativo.");
            }
        }

        alvo.setAtivo(ativo);
        return repository.save(alvo);
    }

    @Transactional
    public UsuarioCaixa alterarSenha(UUID id, String novaSenha) {
        validarSenha(novaSenha);
        UsuarioCaixa alvo = repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Usuário não encontrado."));
        alvo.setSenhaHash(passwordEncoder.encode(novaSenha));
        return repository.save(alvo);
    }

    @Transactional
    public boolean criarInicialSeVazio(String usuarioRaw, String senha) {
        if (repository.count() > 0) {
            return false;
        }
        String usuario = normalizarUsuario(usuarioRaw);
        if (usuario.isEmpty() || usuario.length() > 100 || senha == null || senha.isBlank()) {
            log.error("Tabela usuarios_caixa está vazia e CAIXA_USUARIO/CAIXA_SENHA não foram definidos. "
                    + "Configure ambos no .env para criar o primeiro DONO.");
            return false;
        }
        if (!dentroDoLimiteBcrypt(senha)) {
            throw new IllegalArgumentException("CAIXA_SENHA excede o limite de 72 bytes do BCrypt.");
        }
        if (senha.length() < SENHA_MIN) {
            log.warn("Senha inicial do dono tem menos de {} caracteres; troque via /api/caixa/usuarios.", SENHA_MIN);
        }

        repository.saveAndFlush(new UsuarioCaixa(usuario, passwordEncoder.encode(senha), PerfilCaixa.DONO));
        log.info("Conta inicial de DONO criada a partir do .env: usuario={}", usuario);
        return true;
    }

    private void validarSenha(String senha) {
        if (senha == null || senha.length() < SENHA_MIN) {
            throw new IllegalArgumentException("Senha deve ter pelo menos " + SENHA_MIN + " caracteres.");
        }
        if (!dentroDoLimiteBcrypt(senha)) {
            throw new IllegalArgumentException("Senha deve ter no máximo " + SENHA_MAX_BYTES_BCRYPT + " bytes.");
        }
    }

    private boolean dentroDoLimiteBcrypt(String senha) {
        return senha != null && senha.getBytes(StandardCharsets.UTF_8).length <= SENHA_MAX_BYTES_BCRYPT;
    }
}