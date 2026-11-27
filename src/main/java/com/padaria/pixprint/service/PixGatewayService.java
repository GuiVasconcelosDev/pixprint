package com.padaria.pixprint.service;

import java.math.BigDecimal;

import com.padaria.pixprint.dto.CobrancaPixDto;

public interface PixGatewayService {
    CobrancaPixDto gerarCobranca(BigDecimal valor);
}
