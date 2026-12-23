package com.padaria.pixprint.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;

import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.dto.PixWebHookPayload.PixItem;
import com.padaria.pixprint.service.PedidoService;

class PixWebhookControllerTest {

    private PixItem item(String e2e) {
        return new PixItem(e2e, null, "10.00", OffsetDateTime.parse("2026-12-23T12:00:00Z"), "teste");
    }

    @Test
    void payloadVazioRetorna200() {
        var controller = new PixWebhookController(mock(PedidoService.class));

        ResponseEntity<Void> resp = controller.receberPix(null);

        assertEquals(200, resp.getStatusCode().value());
    }

    @Test
    void conflitoOtimistaRetorna200ParaEvitarLoopDeRetry() {
        PedidoService service = mock(PedidoService.class);
        doThrow(new OptimisticLockingFailureException("conflito"))
                .when(service).processarPixRecebido(any(PixItem.class));
        var controller = new PixWebhookController(service);

        ResponseEntity<Void> resp = controller.receberPix(new PixWebHookPayload(List.of(item("E123456"))));

        assertEquals(200, resp.getStatusCode().value());
    }

    @Test
    void erroInesperadoRetorna500() {
        PedidoService service = mock(PedidoService.class);
        doThrow(new RuntimeException("banco caiu"))
                .when(service).processarPixRecebido(any(PixItem.class));
        var controller = new PixWebhookController(service);

        ResponseEntity<Void> resp = controller.receberPix(new PixWebHookPayload(List.of(item("E999999"))));

        assertEquals(500, resp.getStatusCode().value());
    }
}