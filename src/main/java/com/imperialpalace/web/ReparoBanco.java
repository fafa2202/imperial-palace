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
    }
}
