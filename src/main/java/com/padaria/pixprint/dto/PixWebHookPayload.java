package com.padaria.pixprint.dto;

import java.time.OffsetDateTime;
import java.util.List;


public record PixWebHookPayload(List<PixItem> pix) {

    public record PixItem(
        String endToEndId,
        String txid,
        String valor,
        OffsetDateTime horario,
        String infoPagador
    ) {}
}
