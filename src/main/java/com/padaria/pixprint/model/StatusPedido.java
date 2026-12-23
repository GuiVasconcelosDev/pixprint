package com.padaria.pixprint.model;

import java.util.List;

public enum StatusPedido {
    PENDENTE,
    PAGO,
    IMPRIMINDO,
    IMPRESSO,
    ERRO_IMPRESSAO,
    RETIRADA,
    CANCELADO;

    public static final List<StatusPedido> STATUS_PAGOS = List.of(
            PAGO, IMPRIMINDO, IMPRESSO, ERRO_IMPRESSAO, RETIRADA);
}