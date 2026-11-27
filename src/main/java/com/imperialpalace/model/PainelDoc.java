package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Documento do painel administrativo de um cargo de liderança (JSON):
 * indicadores, equipe, tarefas, financeiro, alertas e relatórios.
 * Editado no painel e salvo no banco.
 */
@Entity
@Table(name = "painel_docs")
public class PainelDoc {

    /** Cargo (ex.: "Gerente Geral"). */
    @Id
    private String cargo;

    /** Conteúdo do painel em JSON. */
    @Column(length = 20000)
    private String conteudo;

    private Instant atualizadoEm;

    public PainelDoc() {}

    public PainelDoc(String cargo, String conteudo, Instant atualizadoEm) {
        this.cargo = cargo;
        this.conteudo = conteudo;
        this.atualizadoEm = atualizadoEm;
    }

    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }
    public String getConteudo() { return conteudo; }
    public void setConteudo(String conteudo) { this.conteudo = conteudo; }
    public Instant getAtualizadoEm() { return atualizadoEm; }
    public void setAtualizadoEm(Instant atualizadoEm) { this.atualizadoEm = atualizadoEm; }
}
