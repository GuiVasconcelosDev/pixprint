package com.padaria.pixprint.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record FechamentoCaixaResponse(
        LocalDate data,
        int quantidadeFichas,
        BigDecimal totalVendido,
        List<ItemCaixaResponse> fichas
) {}