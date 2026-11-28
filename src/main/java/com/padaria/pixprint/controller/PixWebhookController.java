package com.padaria.pixprint.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.service.PedidoService;



@RestController
@RequestMapping("/api/webhooks/pix")
public class PixWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PixWebhookController.class);
    private final PedidoService pedidoService;

    public PixWebhookController(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }

    @PostMapping({"/pix", "/pix/pix"})
    public ResponseEntity<Void> receberPix(@RequestBody PixWebHookPayload payload) {
        if (payload == null || payload.pix() == null) {
            return ResponseEntity.ok().build();
        }

        for (PixWebHookPayload.PixItem item : payload.pix()) {
            try {
                pedidoService.processarPixRecebido(item);
            } catch (Exception e) {
                log.error("Falha ao proceesar Pix endToENdId={}: {}", item.endToEndId(), e.getMessage(), e);
            }
        }

        return ResponseEntity.ok().build();
    }
}
