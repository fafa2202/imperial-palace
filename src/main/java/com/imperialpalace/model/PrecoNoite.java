package com.imperialpalace.model;

import jakarta.persistence.Embeddable;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Preço de UMA noite de uma reserva (lote 2, história 3 — precificação
 * dinâmica). A reserva guarda o preço travado de cada noite no momento da
 * criação (diária base × multiplicador de fim de semana/temporada vigente),
 * então mudar a configuração depois não repricifica estadias já vendidas.
 * Reservas antigas, sem detalhamento, continuam valendo diária × noites.
 */
@Embeddable
public class PrecoNoite {

    private LocalDate data;

    private BigDecimal valor;

    public PrecoNoite() {}

    public PrecoNoite(LocalDate data, BigDecimal valor) {
        this.data = data;
        this.valor = valor;
    }

    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public BigDecimal getValor() { return valor; }
    public void setValor(BigDecimal valor) { this.valor = valor; }
}
