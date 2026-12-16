package com.imperialpalace.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Reparos de esquema que o ddl-auto=update não faz sozinho.
 *
 * O status da reserva é um enum Java mapeado como STRING. O Hibernate
 * cria a coluna no H2 como ENUM nativo com os valores da época — e o
 * update não altera o tipo quando o enum ganha um valor novo. Bancos
 * criados antes do lote 3 (sem NO_SHOW) rejeitavam o no-show com 500
 * ("Value not permitted for column"). Converter a coluna para VARCHAR
 * deixa o enum livre para crescer; o comando é idempotente (num banco
 * novo a coluna já nasce com todos os valores e a conversão é inócua).
 */
@Component
public class ReparoBanco implements CommandLineRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ReparoBanco.class);

    private final JdbcTemplate jdbc;

    public ReparoBanco(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(String... args) {
        try {
            jdbc.execute("ALTER TABLE reservas ALTER COLUMN status SET DATA TYPE VARCHAR(30)");
            LOG.info("ReparoBanco: coluna reservas.status convertida para VARCHAR(30).");
        } catch (Exception e) {
            LOG.warn("ReparoBanco: conversão de reservas.status não aplicada ({}).", e.getMessage());
        }
        // Lote 2: o ddl-auto=update do Hibernate não consegue adicionar
        // colunas booleanas NOT NULL numa tabela que já tem linhas (as
        // linhas antigas ficariam com NULL) — o mapa quebrava com
        // "Column CHECKIN_RECEPCAO_FEITO not found". Com DEFAULT FALSE as
        // linhas antigas nascem com false, que é o valor certo para elas.
        try {
            jdbc.execute("ALTER TABLE reservas ADD COLUMN IF NOT EXISTS checkin_recepcao_feito BOOLEAN DEFAULT FALSE NOT NULL");
            LOG.info("ReparoBanco: coluna reservas.checkin_recepcao_feito garantida.");
        } catch (Exception e) {
            LOG.warn("ReparoBanco: coluna reservas.checkin_recepcao_feito não aplicada ({}).", e.getMessage());
        }
        try {
            jdbc.execute("ALTER TABLE reservas ADD COLUMN IF NOT EXISTS cupom_uso_contabilizado BOOLEAN DEFAULT FALSE NOT NULL");
            LOG.info("ReparoBanco: coluna reservas.cupom_uso_contabilizado garantida.");
        } catch (Exception e) {
            LOG.warn("ReparoBanco: coluna reservas.cupom_uso_contabilizado não aplicada ({}).", e.getMessage());
        }
        // Auditoria de qualidade (backend): colunas novas booleanas NOT NULL e as de trava
        // otimista (@Version) precisam nascer com DEFAULT nas linhas
        // antigas, senão o Hibernate não cria a coluna / a trava quebra.
        String[][] colunas = {
                {"reservas", "pontos_debitados BOOLEAN DEFAULT FALSE NOT NULL"},
                {"reservas", "pontos_complemento_creditado BOOLEAN DEFAULT FALSE NOT NULL"},
                {"reservas", "version BIGINT DEFAULT 0"},
                {"contas", "version BIGINT DEFAULT 0"},
                {"quartos", "version BIGINT DEFAULT 0"},
                {"cupons", "version BIGINT DEFAULT 0"},
                {"cartoes_salvos", "version BIGINT DEFAULT 0"},
        };
        for (String[] c : colunas) {
            try {
                jdbc.execute("ALTER TABLE " + c[0] + " ADD COLUMN IF NOT EXISTS " + c[1]);
            } catch (Exception e) {
                LOG.warn("ReparoBanco: coluna {}.{} não aplicada ({}).", c[0], c[1], e.getMessage());
            }
        }
        normalizarVersoes(jdbc);
    }

    /**
     * Linhas antigas com version NULL: a trava otimista espera número —
     * atualizar uma linha assim pelo Hibernate quebra (NPE no incremento
     * da versão). Chamado também na inicialização dos services, ANTES do
     * seed/migração (o CommandLineRunner roda tarde demais para isso).
     */
    public static void normalizarVersoes(JdbcTemplate jdbc) {
        if (jdbc == null) return;
        for (String tabela : new String[]{"reservas", "contas", "quartos", "cupons", "cartoes_salvos"}) {
            try {
                jdbc.execute("UPDATE " + tabela + " SET version = 0 WHERE version IS NULL");
            } catch (Exception e) {
                LOG.warn("ReparoBanco: version de {} não normalizada ({}).", tabela, e.getMessage());
            }
        }
    }
}
