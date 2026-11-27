package com.imperialpalace.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Um item do extrato ao vivo (Live Folio). Ex.: água do frigobar, R$ 8,00.
 * Guarda preço de 1 unidade e quantidade — o total da linha é preço × quantidade.
 */
@Entity
@Table(name = "consumos")
public class Consumo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "reserva_id")
    @JsonIgnore
    private Reserva reserva;

    private String descricao;

    /** Preço de 1 unidade. */
    private BigDecimal precoUnitario;

    private int quantidade = 1;

    private Instant quando;

    public Consumo() {}

    public Consumo(String descricao, BigDecimal valor, Instant quando) {
        this(descricao, valor, 1, quando);
    }

    public Consumo(String descricao, BigDecimal precoUnitario, int quantidade, Instant quando) {
        this.descricao = descricao;
        this.precoUnitario = precoUnitario;
        this.quantidade = quantidade;
        this.quando = quando;
    }

    /** Total da linha: preço unitário × quantidade. */
    public BigDecimal valor() {
        return (precoUnitario == null ? BigDecimal.ZERO : precoUnitario)
                .multiply(BigDecimal.valueOf(quantidade))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Reserva getReserva() { return reserva; }
    public void setReserva(Reserva reserva) { this.reserva = reserva; }
    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }
    public BigDecimal getPrecoUnitario() { return precoUnitario; }
    public void setPrecoUnitario(BigDecimal precoUnitario) { this.precoUnitario = precoUnitario; }
    public int getQuantidade() { return quantidade; }
    public void setQuantidade(int quantidade) { this.quantidade = quantidade; }
    public BigDecimal getValor() { return valor(); }
    public Instant getQuando() { return quando; }
    public void setQuando(Instant quando) { this.quando = quando; }

    /** Acessores no estilo do modelo antigo. */
    public String descricao() { return descricao; }
    public Instant quando() { return quando; }
}
