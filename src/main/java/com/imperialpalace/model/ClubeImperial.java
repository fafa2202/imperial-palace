package com.imperialpalace.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Clube Imperial — programa de fidelidade.
 *
 * - 1 ponto por R$ 1 gasto na estadia (diárias + consumo).
 * - Níveis pelo total de pontos na vida: Bronze (×1), Prata (×1,25),
 *   Ouro (×1,5) e Diamante (×2).
 * - Pontos em dobro no mês do aniversário.
 * - 1.000 pontos = R$ 50 de desconto (combinável com o plano).
 */
public final class ClubeImperial {

    public static final long PONTOS_PARA_50_REAIS = 1_000;
    public static final BigDecimal DESCONTO_POR_1000_PONTOS = new BigDecimal("50.00");

    private ClubeImperial() {}

    public static String nivel(long pontosVitalicios) {
        if (pontosVitalicios >= 15_000) return "Diamante";
        if (pontosVitalicios >= 5_000) return "Ouro";
        if (pontosVitalicios >= 1_000) return "Prata";
        return "Bronze";
    }

    /** Multiplicador do nível (sem o bônus de aniversário). */
    public static BigDecimal multiplicador(long pontosVitalicios) {
        return switch (nivel(pontosVitalicios)) {
            case "Diamante" -> new BigDecimal("2");
            case "Ouro" -> new BigDecimal("1.5");
            case "Prata" -> new BigDecimal("1.25");
            default -> BigDecimal.ONE;
        };
    }

    /** Pontos que faltam para o próximo nível (0 se já for Diamante). */
    public static long pontosParaProximoNivel(long pontosVitalicios) {
        if (pontosVitalicios >= 15_000) return 0;
        if (pontosVitalicios >= 5_000) return 15_000 - pontosVitalicios;
        if (pontosVitalicios >= 1_000) return 5_000 - pontosVitalicios;
        return 1_000 - pontosVitalicios;
    }

    public static boolean ehMesAniversario(LocalDate dataNascimento, LocalDate hoje) {
        return dataNascimento != null && hoje != null
                && dataNascimento.getMonth() == hoje.getMonth();
    }

    /** Multiplicador efetivo: nível × 2 se for o mês do aniversário. */
    public static BigDecimal multiplicadorEfetivo(long pontosVitalicios,
                                                  LocalDate dataNascimento, LocalDate hoje) {
        BigDecimal mult = multiplicador(pontosVitalicios);
        if (ehMesAniversario(dataNascimento, hoje)) {
            mult = mult.multiply(new BigDecimal("2"));
        }
        return mult;
    }

    /** Pontos ganhos sobre um valor gasto, já com o multiplicador. */
    public static long pontosPorValor(BigDecimal valor, BigDecimal multiplicador) {
        if (valor == null || valor.signum() <= 0) return 0;
        return valor.multiply(multiplicador).setScale(0, RoundingMode.HALF_UP).longValue();
    }

    /** Desconto em R$ para uma quantidade de pontos (múltiplo de 1.000). */
    public static BigDecimal descontoPorPontos(long pontos) {
        long blocos = Math.max(0, pontos / PONTOS_PARA_50_REAIS);
        return DESCONTO_POR_1000_PONTOS.multiply(BigDecimal.valueOf(blocos));
    }
}
