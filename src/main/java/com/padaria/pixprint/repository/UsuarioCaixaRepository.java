package com.padaria.pixprint.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.padaria.pixprint.model.PerfilCaixa;
import com.padaria.pixprint.model.UsuarioCaixa;

public interface UsuarioCaixaRepository extends JpaRepository<UsuarioCaixa, UUID> {

    Optional<UsuarioCaixa> findByUsuario(String usuario);

    boolean existsByUsuario(String usuario);

    long countByPerfilAndAtivoTrue(PerfilCaixa perfil);

    List<UsuarioCaixa> findAllByOrderByUsuarioAsc();
}