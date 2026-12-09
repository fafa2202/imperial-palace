package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Uma mensagem do Chat ao vivo: texto e/ou foto (data URL, redimensionada
 * no navegador para ~512px, como a foto de perfil). {@code lida} significa
 * "lida pelo outro lado": a equipe marca como lida ao abrir a conversa e
 * o hóspede também — é daí que sai a bolinha de não lidas de cada lado.
 */
@Entity
@Table(name = "mensagens_chat")
public class MensagemChat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String conversaId;

    /** E-mail de quem enviou (hóspede ou conta da equipe). */
    private String remetenteEmail;

    /** Nome de quem enviou, como aparece na conversa. */
    private String remetenteNome;

    /** HOSPEDE ou EQUIPE. */
    private String remetenteTipo;

    @Column(length = 2000)
    private String texto;

    /** Foto da mensagem (data URL image/jpeg|png|webp) — null quando é só texto. */
    @Lob
    private String fotoUrl;

    private Instant criadoEm;

    /** Lida pelo outro lado. */
    private boolean lida;

    public MensagemChat() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getConversaId() { return conversaId; }
    public void setConversaId(String conversaId) { this.conversaId = conversaId; }
    public String getRemetenteEmail() { return remetenteEmail; }
    public void setRemetenteEmail(String remetenteEmail) { this.remetenteEmail = remetenteEmail; }
    public String getRemetenteNome() { return remetenteNome; }
    public void setRemetenteNome(String remetenteNome) { this.remetenteNome = remetenteNome; }
    public String getRemetenteTipo() { return remetenteTipo; }
    public void setRemetenteTipo(String remetenteTipo) { this.remetenteTipo = remetenteTipo; }
    public String getTexto() { return texto; }
    public void setTexto(String texto) { this.texto = texto; }
    public String getFotoUrl() { return fotoUrl; }
    public void setFotoUrl(String fotoUrl) { this.fotoUrl = fotoUrl; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
    public boolean isLida() { return lida; }
    public void setLida(boolean lida) { this.lida = lida; }
}
