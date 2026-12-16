package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Cupom promocional (lote 2, história 3). Só o Gerente Geral cria, edita
 * e desativa. O desconto incide sobre o subtotal das diárias APÓS o
 * desconto do plano. O uso é contabilizado UMA vez, no pagamento da
 * reserva (não na criação). Sem limite de usos, o cupom vale para
 * quantas reservas forem — mas só uma vez por reserva.
 */
@Entity
@Table(name = "cupons")
public class Cupom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Código em maiúsculas, único (ex.: BEMVINDO10). */
    @Column(unique = true)
    private String codigo;

    /** "PERCENTUAL" (% do subtotal) ou "FIXO" (R$). */
    private String tipo = "PERCENTUAL";

    /** Percentual (0–100) ou valor fixo em R$, conforme o tipo. */
    private BigDecimal valor = BigDecimal.ZERO;

    private LocalDate validadeInicio;

    private LocalDate validadeFim;

    /** Máximo de usos no total; nulo = ilimitado. */
    private Integer limiteUsos;

    /** Valor mínimo do subtotal das diárias (após o plano) para aplicar. */
    private BigDecimal valorMinimo = BigDecimal.ZERO;

    private boolean ativo = true;

    /** Quantas reservas já pagaram com este cupom. */
    private int usos = 0;

    @Version
    private Long version;

    public Cupom() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public BigDecimal getValor() { return valor; }
    public void setValor(BigDecimal valor) { this.valor = valor; }
    public LocalDate getValidadeInicio() { return validadeInicio; }
    public void setValidadeInicio(LocalDate validadeInicio) { this.validadeInicio = validadeInicio; }
    public LocalDate getValidadeFim() { return validadeFim; }
    public void setValidadeFim(LocalDate validadeFim) { this.validadeFim = validadeFim; }
    public Integer getLimiteUsos() { return limiteUsos; }
    public void setLimiteUsos(Integer limiteUsos) { this.limiteUsos = limiteUsos; }
    public BigDecimal getValorMinimo() { return valorMinimo; }
    public void setValorMinimo(BigDecimal valorMinimo) { this.valorMinimo = valorMinimo; }
    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }
    public int getUsos() { return usos; }
    @JsonIgnore
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public void setUsos(int usos) { this.usos = usos; }
}
