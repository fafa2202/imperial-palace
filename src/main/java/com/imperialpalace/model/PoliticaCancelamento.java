package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * Política de cancelamento (história 1): janela gratuita e multa,
 * configuráveis pelo Gerente Geral no painel administrativo.
 * Uma única linha (id = 1); sem linha, valem os padrões abaixo.
 */
@Entity
@Table(name = "politica_cancelamento")
public class PoliticaCancelamento {

    @Id
    private Long id = 1L;

    /** Cancelar com esta antecedência (horas antes do check-in) é gratuito. */
    private int janelaGratuitaHoras = 48;

    /** Modo da multa dentro da janela: "DIARIA" (1 diária) ou "PERCENTUAL" (% do total pago). */
    private String modoMulta = "DIARIA";

    /** Percentual da multa quando o modo é PERCENTUAL (1–100). */
    private BigDecimal percentualMulta = new BigDecimal("50.00");

    public PoliticaCancelamento() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public int getJanelaGratuitaHoras() { return janelaGratuitaHoras; }
    public void setJanelaGratuitaHoras(int janelaGratuitaHoras) { this.janelaGratuitaHoras = janelaGratuitaHoras; }
    public String getModoMulta() { return modoMulta; }
    public void setModoMulta(String modoMulta) { this.modoMulta = modoMulta; }
    public BigDecimal getPercentualMulta() { return percentualMulta; }
    public void setPercentualMulta(BigDecimal percentualMulta) { this.percentualMulta = percentualMulta; }
}
