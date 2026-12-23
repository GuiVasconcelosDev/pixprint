package com.padaria.pixprint.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.PixWebHookPayload;
import com.padaria.pixprint.service.PedidoService;

@RestController
@RequestMapping("/api/webhooks/pix")
public class PixWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PixWebhookController.class);
    private static final int MAX_ITENS_POR_AVISO = 100;

    private final PedidoService pedidoService;

    public PixWebhookController(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }

    @PostMapping({"/pix", "/{segredo}/pix"})
    public ResponseEntity<Void> receberPix(@RequestBody(required = false) PixWebHookPayload payload) {
        // Permite POST vazio de validação do PSP/Sicredi retornando 200 OK
        if (payload == null || payload.pix() == null) {
            return ResponseEntity.ok().build();
        }

        if (payload.pix().size() > MAX_ITENS_POR_AVISO) {
            log.warn("Aviso de Pix recusado: {} itens (limite {})", payload.pix().size(), MAX_ITENS_POR_AVISO);
            return ResponseEntity.badRequest().build();
        }

        boolean falhaTemporaria = false;

        for (PixWebHookPayload.PixItem item : payload.pix()) {
            String e2eLog = (item != null && item.endToEndId() != null)
                    ? AuditoriaService.limpar(item.endToEndId(), 100)
                    : "ausente";
            try {
                pedidoService.processarPixRecebido(item);
            } catch (DataIntegrityViolationException e) {
                log.info("Pix duplicado ignorado: endToEndId={}", e2eLog);
            } catch (OptimisticLockingFailureException e) {
                // Concorrência em pedido já atualizado: responder 200 evita loop de retry do Sicredi
                log.warn("Conflito concorrente ao processar Pix endToEndId={}; ignorado.", e2eLog);
            } catch (IllegalArgumentException e) {
                log.warn("Pix ignorado por dados inválidos: endToEndId={} motivo={}", e2eLog, e.getMessage());
            } catch (Exception e) {
                log.error("Falha ao processar Pix endToEndId={}: {}", e2eLog, e.getMessage(), e);
                falhaTemporaria = true;
            }
        }

        return falhaTemporaria ? ResponseEntity.status(500).build() : ResponseEntity.ok().build();
    }
}