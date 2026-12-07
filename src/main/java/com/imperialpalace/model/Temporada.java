package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Período de temporada (lote 2, história 3): intervalo de datas com
 * multiplicador próprio sobre a diária base (1,0–3,0). Quando uma noite
 * cai numa temporada E num fim de semana, vale o MAIOR dos dois
 * multiplicadores — nunca os dois somados. Só o Gerente Geral configura.
 */
@Entity
@Table(name = "temporadas")
public class Temporada {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String nome;

    private LocalDate inicio;

    private LocalDate fim;

    private BigDecimal multiplicador = new BigDecimal("1.20");

    public Temporada() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public LocalDate getInicio() { return inicio; }
    public void setInicio(LocalDate inicio) { this.inicio = inicio; }
    public LocalDate getFim() { return fim; }
    public void setFim(LocalDate fim) { this.fim = fim; }
    public BigDecimal getMultiplicador() { return multiplicador; }
    public void setMultiplicador(BigDecimal multiplicador) { this.multiplicador = multiplicador; }
}
