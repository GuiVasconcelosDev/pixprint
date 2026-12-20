package com.padaria.pixprint.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AuditoriaService {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaService.class);

    private final AuditoriaRepository repository;

    public AuditoriaService(AuditoriaRepository repository) {
        this.repository = repository;
    }

    public void registrar(String usuario, String acao, String alvo, String detalhe, String ip) {
        try {
            repository.save(new Auditoria(
                    limpar(usuario, 100), limpar(acao, 40), limpar(alvo, 120), limpar(detalhe, 255), limpar(ip, 64)));
        } catch (Exception e) {
            
            log.error("Falha ao gravar auditoria acao={}: {}", acao, e.getMessage());
        }
    }

   
    public static String limpar(String texto, int max) {
        if (texto == null) return null;
        String semQuebras = texto.replaceAll("[\\r\\n\\t]", "_");
        return semQuebras.length() > max ? semQuebras.substring(0, max) : semQuebras;
    }
}