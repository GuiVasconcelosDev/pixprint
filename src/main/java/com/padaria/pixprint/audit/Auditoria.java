package com.padaria.pixprint.audit;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "auditoria")
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "ocorrido_em", nullable = false)
    private OffsetDateTime ocorridoEm;

    @Column(length = 100)
    private String usuario;

    @Column(nullable = false, length = 40)
    private String acao;

    @Column(length = 120)
    private String alvo;

    @Column(length = 255)
    private String detalhe;

    @Column(length = 64)
    private String ip;

    
    protected Auditoria() {
    }

    
    public Auditoria(String usuario, String acao, String alvo, String detalhe, String ip) {
        this.ocorridoEm = OffsetDateTime.now();
        this.usuario = usuario;
        this.acao = acao;
        this.alvo = alvo;
        this.detalhe = detalhe;
        this.ip = ip;
    }

    public UUID getId() {
        return id;
    }

    public OffsetDateTime getOcorridoEm() {
        return ocorridoEm;
    }

    public String getUsuario() {
        return usuario;
    }

    public String getAcao() {
        return acao;
    }

    public String getAlvo() {
        return alvo;
    }

    public String getDetalhe() {
        return detalhe;
    }

    public String getIp() {
        return ip;
    }

    
}
