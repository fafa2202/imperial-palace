package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Um story do Chat ao vivo: foto + legenda curta, postado por um hóspede
 * logado, visível para todos os hóspedes logados na linha de Stories.
 * Vale 24 horas (padrão de stories) e some depois disso — a lista só
 * devolve os que ainda não expiraram. O autor apaga o próprio story;
 * a equipe pode remover qualquer story.
 */
@Entity
@Table(name = "stories_chat")
public class StoryChat {

    @Id
    private String id;

    /** E-mail da conta do hóspede autor. */
    private String autorEmail;

    private String autorNome;

    /** Foto do story (data URL image/jpeg|png|webp, ~512px). */
    @Lob
    private String fotoUrl;

    @Column(length = 200)
    private String legenda;

    private Instant criadoEm;

    /** criadoEm + 24h. */
    private Instant expiraEm;

    public StoryChat() {}

    public StoryChat(String id, String autorEmail, String autorNome, String fotoUrl,
                     String legenda, Instant criadoEm, Instant expiraEm) {
        this.id = id;
        this.autorEmail = autorEmail;
        this.autorNome = autorNome;
        this.fotoUrl = fotoUrl;
        this.legenda = legenda;
        this.criadoEm = criadoEm;
        this.expiraEm = expiraEm;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getAutorEmail() { return autorEmail; }
    public void setAutorEmail(String autorEmail) { this.autorEmail = autorEmail; }
    public String getAutorNome() { return autorNome; }
    public void setAutorNome(String autorNome) { this.autorNome = autorNome; }
    public String getFotoUrl() { return fotoUrl; }
    public void setFotoUrl(String fotoUrl) { this.fotoUrl = fotoUrl; }
    public String getLegenda() { return legenda; }
    public void setLegenda(String legenda) { this.legenda = legenda; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
    public Instant getExpiraEm() { return expiraEm; }
    public void setExpiraEm(Instant expiraEm) { this.expiraEm = expiraEm; }
}
