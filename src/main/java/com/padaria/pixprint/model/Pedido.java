package com.padaria.pixprint.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "pedidos")
public class Pedido {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(unique = true)
    private String txid;

    @Column(unique = true)
    private String endToEndId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusPedido status = StatusPedido.PENDENTE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FormaPagamento formaPagamento = FormaPagamento.PIX;

    @Version
    @Column(name = "version", nullable = false)
    private Long versao;

    @Column(name = "nome_pagador", length = 120)
    private String nomePagador;

    private OffsetDateTime criadoEm = OffsetDateTime.now();
    private OffsetDateTime pagoEm;
    private OffsetDateTime impressoEm;
    private OffsetDateTime retiradoEm;
    private OffsetDateTime reimpressoEm;
    private String reimpressoPor;

    public String getReferencia() {
        return (endToEndId != null && !endToEndId.isBlank()) ? endToEndId : txid;
    }

    public String getCodigoFicha() {
    String ref = getReferencia();
    if (ref == null) return "";
    String curta = ref.length() > 8 ? ref.substring(ref.length() - 8) : ref;
    return curta.toUpperCase(Locale.ROOT);
}
    public UUID getId() {
        return id;
    }

    public BigDecimal getValor() {
        return valor;
    }

    public void setValor(BigDecimal valor) {
        this.valor = valor;
    }

    public String getTxid() {
        return txid;
    }

    public void setTxid(String txid) {
        this.txid = txid;
    }

    public String getEndToEndId() {
        return endToEndId;
    }

    public void setEndToEndId(String endToEndId) {
        this.endToEndId = endToEndId;
    }

    public StatusPedido getStatus() {
        return status;
    }

    public void setStatus(StatusPedido status) {
        this.status = status;
    }

    public OffsetDateTime getCriadoEm() {
        return criadoEm;
    }

    public void setCriadoEm(OffsetDateTime criadoEm) {
        this.criadoEm = criadoEm;
    }

    public OffsetDateTime getPagoEm() {
        return pagoEm;
    }

    public void setPagoEm(OffsetDateTime pagoEm) {
        this.pagoEm = pagoEm;
    }

    public OffsetDateTime getImpressoEm() {
        return impressoEm;
    }

    public void setImpressoEm(OffsetDateTime impressoEm) {
        this.impressoEm = impressoEm;
    }

    public OffsetDateTime getRetiradoEm() {
        return retiradoEm;
    }

    public void setRetiradoEm(OffsetDateTime retiradoEm) {
        this.retiradoEm = retiradoEm;
    }

    public OffsetDateTime getReimpressoEm() {
        return reimpressoEm;
    }

    public void setReimpressoEm(OffsetDateTime reimpressoEm) {
        this.reimpressoEm = reimpressoEm;
    }

    public String getReimpressoPor() {
        return reimpressoPor;
    }

    public void setReimpressoPor(String reimpressoPor) {
        this.reimpressoPor = reimpressoPor;
    }

	public FormaPagamento getFormaPagamento() {
		return formaPagamento;
	}

	public void setFormaPagamento(FormaPagamento formaPagamento) {
		this.formaPagamento = formaPagamento;
	}

    public Long getVersion() {
        return versao;
    }

    public String getNomePagador() {
        return nomePagador;
    }

    public void setNomePagador(String nomePagador) {
        this.nomePagador = nomePagador;
    }
}