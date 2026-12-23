package com.padaria.pixprint.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;

public interface PedidoRepository extends JpaRepository<Pedido, UUID> {

    boolean existsByEndToEndId(String endToEndId);

    Optional<Pedido> findByTxid(String txid);

    Optional<Pedido> findByChaveIdempotencia(String chaveIdempotencia);

    List<Pedido> findByStatusOrderByPagoEmAsc(StatusPedido status);

    List<Pedido> findByStatusInAndPagoEmGreaterThanEqualAndPagoEmLessThanOrderByPagoEmDesc(
            List<StatusPedido> statuses,
            OffsetDateTime inicio,
            OffsetDateTime fimExclusivo);

    List<Pedido> findTop20ByStatusAndPagoEmGreaterThanEqualOrderByPagoEmAsc(
            StatusPedido status,
            OffsetDateTime inicio);

    long countByStatusAndPagoEmGreaterThanEqual(StatusPedido status, OffsetDateTime inicio);

    long countByStatusAndPagoEmGreaterThanEqualAndPagoEmLessThan(
            StatusPedido status,
            OffsetDateTime inicio,
            OffsetDateTime fimExclusivo);

    long countByStatusAndImpressaoIniciadaEmLessThanAndPagoEmGreaterThanEqual(
            StatusPedido status,
            OffsetDateTime limiteTravado,
            OffsetDateTime inicio);

    long countByStatusAndImpressaoIniciadaEmLessThanAndPagoEmGreaterThanEqualAndPagoEmLessThan(
            StatusPedido status,
            OffsetDateTime limiteTravado,
            OffsetDateTime inicio,
            OffsetDateTime fimExclusivo);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Pedido p
               SET p.status = com.padaria.pixprint.model.StatusPedido.IMPRIMINDO,
                   p.impressaoIniciadaEm = :agora,
                   p.versao = p.versao + 1
             WHERE p.id = :id
               AND p.status IN :statusPermitidos
            """)
    int reservarParaImpressao(
            @Param("id") UUID id,
            @Param("statusPermitidos") List<StatusPedido> statusPermitidos,
            @Param("agora") OffsetDateTime agora);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Pedido p
               SET p.impressaoIniciadaEm = :agora,
                   p.versao = p.versao + 1
             WHERE p.id = :id
               AND p.status = com.padaria.pixprint.model.StatusPedido.IMPRIMINDO
               AND p.impressaoIniciadaEm < :limiteTravado
            """)
    int reassumirImpressaoTravada(
            @Param("id") UUID id,
            @Param("limiteTravado") OffsetDateTime limiteTravado,
            @Param("agora") OffsetDateTime agora);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Pedido p
               SET p.status = com.padaria.pixprint.model.StatusPedido.IMPRESSO,
                   p.impressoEm = COALESCE(p.impressoEm, :agora),
                   p.impressaoIniciadaEm = NULL,
                   p.versao = p.versao + 1
             WHERE p.id = :id
               AND p.status = com.padaria.pixprint.model.StatusPedido.IMPRIMINDO
            """)
    int concluirImpressao(@Param("id") UUID id, @Param("agora") OffsetDateTime agora);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Pedido p
               SET p.status = com.padaria.pixprint.model.StatusPedido.IMPRESSO,
                   p.impressoEm = COALESCE(p.impressoEm, :agora),
                   p.reimpressoEm = :agora,
                   p.reimpressoPor = :operador,
                   p.impressaoIniciadaEm = NULL,
                   p.versao = p.versao + 1
             WHERE p.id = :id
               AND p.status = com.padaria.pixprint.model.StatusPedido.IMPRIMINDO
            """)
    int concluirReimpressao(
            @Param("id") UUID id,
            @Param("agora") OffsetDateTime agora,
            @Param("operador") String operador);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Pedido p
               SET p.status = com.padaria.pixprint.model.StatusPedido.ERRO_IMPRESSAO,
                   p.impressaoIniciadaEm = NULL,
                   p.versao = p.versao + 1
             WHERE p.id = :id
               AND p.status = com.padaria.pixprint.model.StatusPedido.IMPRIMINDO
            """)
    int marcarErroImpressao(@Param("id") UUID id);
}