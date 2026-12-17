package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Sessão de login persistida no banco (§69): o token que vai para o
 * navegador é um UUID; aqui fica só o SHA-256 dele. Antes a sessão vivia
 * só em memória — quando a hospedagem reiniciava/dormia (Render free),
 * todo mundo era deslogado e não conseguia voltar. Agora a sessão
 * sobrevive ao reinício do app e vale 365 dias, renovando com o uso (login salvo, §70).
 */
@Entity
@Table(name = "sessoes_conta", indexes = @Index(name = "idx_sessao_conta_email", columnList = "contaEmail"))
public class SessaoConta {

    /** SHA-256 (hex) do token entregue ao navegador — nunca o token em si. */
    @Id
    private String id;

    private String contaEmail;

    private Instant criadoEm;

    private Instant expiraEm;

    private Instant ultimoUsoEm;

    public SessaoConta() {}

    public SessaoConta(String id, String contaEmail, Instant criadoEm, Instant expiraEm) {
        this.id = id;
        this.contaEmail = contaEmail;
        this.criadoEm = criadoEm;
        this.expiraEm = expiraEm;
        this.ultimoUsoEm = criadoEm;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getContaEmail() { return contaEmail; }
    public void setContaEmail(String contaEmail) { this.contaEmail = contaEmail; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
    public Instant getExpiraEm() { return expiraEm; }
    public void setExpiraEm(Instant expiraEm) { this.expiraEm = expiraEm; }
    public Instant getUltimoUsoEm() { return ultimoUsoEm; }
    public void setUltimoUsoEm(Instant ultimoUsoEm) { this.ultimoUsoEm = ultimoUsoEm; }
}
