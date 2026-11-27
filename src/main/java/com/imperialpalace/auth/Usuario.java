package com.imperialpalace.auth;

import java.util.List;

/**
 * Conta do Imperial Palace (visão pública, sem senha).
 *
 * As contas da equipe são de demonstração por cargo: não há senha guardada
 * por pessoa — todas usam a mesma senha de demonstração ("imperial123"),
 * guardada no banco só como hash BCrypt. Login real por pessoa exigiria
 * uma conta por funcionário (ver README).
 */
public record Usuario(
        String usuario,
        String nome,
        String cargo,
        String setor,
        String respondeA,
        String descricao,
        List<String> permissoes
) {
    public boolean isCliente() {
        return "Cliente".equals(cargo);
    }

    /** Visão pública da conta (nunca inclui senha — nem a de demonstração). */
    public java.util.Map<String, Object> publico() {
        return java.util.Map.of(
                "usuario", usuario,
                "nome", nome,
                "cargo", cargo,
                "setor", setor,
                "respondeA", respondeA,
                "descricao", descricao);
    }
}
