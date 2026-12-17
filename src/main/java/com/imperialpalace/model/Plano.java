package com.imperialpalace.model;

import java.math.BigDecimal;

/**
 * Planos do Imperial Palace — desconto aplicado nas diárias, na reserva
 * e no extrato. O desconto do plano combina com o desconto de pontos
 * do Clube Imperial.
 */
public enum Plano {
    ESSENCIAL("Essencial", new BigDecimal("0.10"), BigDecimal.ZERO),
    PLUS("Plus", new BigDecimal("0.20"), new BigDecimal("49.00")),
    PREMIUM("Premium", new BigDecimal("0.30"), new BigDecimal("99.00"));

    private final String nome;
    /** Fração de desconto nas diárias (0.10 = 10%). */
    private final BigDecimal desconto;
    /** Mensalidade (0 = grátis). */
    private final BigDecimal mensalidade;

    Plano(String nome, BigDecimal desconto, BigDecimal mensalidade) {
        this.nome = nome;
        this.desconto = desconto;
        this.mensalidade = mensalidade;
    }

    public String getNome() { return nome; }
    public BigDecimal getDesconto() { return desconto; }
    public BigDecimal getMensalidade() { return mensalidade; }

    /**
     * Converte o nome do plano. Sem plano (null, vazio ou desconhecido) o
     * hóspede paga o valor cheio: conta nova começa SEM plano e o desconto
     * (Essencial 10%, Plus 20%, Premium 30%) só vale depois de ativar o
     * plano na aba Planos — aí ele fica gravado na conta (§66).
     */
    public static Plano de(String nome) {
        if (nome == null || nome.isBlank()) return null;
        try {
            return Plano.valueOf(nome.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
