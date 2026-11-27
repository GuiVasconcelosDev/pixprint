package com.padaria.pixprint.dto;

import jakarta.validation.constraints.NotBlank;

public record PixWebHookPayload(
    @NotBlank String txid,
    @NotBlank String endToEndId
) {}
