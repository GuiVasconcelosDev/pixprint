package com.padaria.pixprint.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;



@Entity
@Table(name = "pedidos")
public class Pedido {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private BigDecimal valor;

    @Column(unique = true)
    private String txid;

    @Column(unique = true)
    private String endToEndId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusPedido status = StatusPedido.PENDENTE;

    private LocalDateTime criadoEm = LocalDateTime.now();
    private LocalDateTime pagoEm;
    private LocalDateTime impressoEm;
    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }
    public LocalDateTime getPagoEm() {
        return pagoEm;
    }
    public LocalDateTime getImpressoEm() {
        return impressoEm;
    }
    public BigDecimal getValor() {
        return valor;
    }
    public String getTxid() {
        return txid;
    }
    public void setEndToEndId(String endToEndId) {
        this.endToEndId = endToEndId;
    }
    public void setPagoEm(LocalDateTime pagoEm) {
        this.pagoEm = pagoEm;
    }
    public String getEndToEndId() {
        return endToEndId;
    }
    public StatusPedido getStatus() {
        return status;
    }
   
    public void setStatus(StatusPedido status) {
        this.status = status;
    }
    public void setCriadoEm(LocalDateTime criadoEm) {
        this.criadoEm = criadoEm;
    }
    public void setImpressoEm(LocalDateTime impressoEm) {
        this.impressoEm = impressoEm;
    }
    public void setValor(BigDecimal valor) {
        this.valor = valor;
    }
    public void setTxid(String txid) {
        this.txid = txid;
    }
    public UUID getId() {
        return id;
    }

    
}
