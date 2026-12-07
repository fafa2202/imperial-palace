package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * Precificação dinâmica (lote 2, história 3): tarifa de fim de semana.
 * Uma única linha (id = 1); sem linha, valem os padrões abaixo.
 * Sexta e sábado usam a diária base × multiplicador quando ativo
 * (padrão: ativo, 1,2× = +20%).
 */
@Entity
@Table(name = "config_preco")
public class ConfigPreco {

    @Id
    private Long id = 1L;

    /** Fim de semana com tarifa própria (desligar volta tudo para a diária base). */
    private boolean fimSemanaAtivo = true;

    /** Multiplicador da diária nas noites de sexta e sábado (1,0–3,0). */
    private BigDecimal multiplicadorFimSemana = new BigDecimal("1.20");

    public ConfigPreco() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public boolean isFimSemanaAtivo() { return fimSemanaAtivo; }
    public void setFimSemanaAtivo(boolean fimSemanaAtivo) { this.fimSemanaAtivo = fimSemanaAtivo; }
    public BigDecimal getMultiplicadorFimSemana() { return multiplicadorFimSemana; }
    public void setMultiplicadorFimSemana(BigDecimal multiplicadorFimSemana) { this.multiplicadorFimSemana = multiplicadorFimSemana; }
}
