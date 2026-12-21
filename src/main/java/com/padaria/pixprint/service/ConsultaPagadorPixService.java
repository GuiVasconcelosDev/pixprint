package com.padaria.pixprint.service;

import java.util.UUID;

public interface ConsultaPagadorPixService {

    void enriquecerNomePagadorAsync(UUID pedidoId, String endToEndId);
}