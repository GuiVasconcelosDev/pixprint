package com.padaria.pixprint.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;

public interface PedidoRepository extends JpaRepository<Pedido, UUID> {

    boolean existsByEndToEndId(String endToEndId);

    Optional<Pedido> findByTxid(String txid);

    List<Pedido> findByStatusOrderByPagoEmAsc(StatusPedido status);

   List<Pedido> findByStatusInAndPagoEmGreaterThanEqualAndPagoEmLessThanOrderByPagoEmDesc(
        List<StatusPedido> statuses,
        OffsetDateTime inicio,
        OffsetDateTime fimExclusivo
);

    List<Pedido> findTop20ByStatusAndPagoEmGreaterThanEqualOrderByPagoEmAsc(
        StatusPedido status,
        OffsetDateTime inicio
);

}