package com.padaria.pixprint.dto;

import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PixWebHookPayload(List<PixItem> pix) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PixItem(
        String endToEndId,
        String txid,
        String valor,
        OffsetDateTime horario,
        String infoPagador,
        Pagador pagador
    ) {
        public PixItem(
            String endToEndId,
            String txid,
            String valor,
            OffsetDateTime horario,
            String infoPagador
        ) {
            this(endToEndId, txid, valor, horario, infoPagador, null);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Pagador(String nome) {}
}