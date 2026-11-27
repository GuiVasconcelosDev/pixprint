package com.padaria.pixprint.service;

import com.padaria.pixprint.dto.CobrancaPixDto;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

@Service
@Profile("dev")
@ConditionalOnProperty(name = "pix.gateway", havingValue = "mock")
public class MockPixGatewayService implements PixGatewayService {

    @Override
    public CobrancaPixDto gerarCobranca(BigDecimal valor) {
        String sufixo = UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 19)
                .toUpperCase();

        String txid = "PADARIA" + sufixo;
        String valorFormatado = String.format(Locale.US, "%.2f", valor);

        String qrCodeSimulado = "00020126580014br.gov.bcb.pix0136chave-pix-padaria"
                + "52040000530398654" + String.format("%02d", valorFormatado.length()) + valorFormatado
                + "5802BR" + txid;

        return new CobrancaPixDto(txid, qrCodeSimulado);
    }
}