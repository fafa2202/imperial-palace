package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Uma conversa do Chat ao vivo: um hóspede com um canal da equipe
 * (Recepção, Concierge, Spa ou Restaurante). Uma conversa por canal —
 * o hóspede não conversa com outros hóspedes, e a equipe responde pelo
 * painel do seu canal (ver ChatService.canalDoChat).
 */
@Entity
@Table(name = "conversas_chat", uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uk_conversa_hospede_canal", columnNames = {"hospede_email", "canal"}))
public class ConversaChat {

    @Id
    private String id;

    /** E-mail da conta do hóspede. */
    private String hospedeEmail;

    /** Canal: RECEPCAO, CONCIERGE, SPA ou RESTAURANTE. */
    private String canal;

    private Instant criadoEm;

    private Instant atualizadoEm;

    public ConversaChat() {}

    public ConversaChat(String id, String hospedeEmail, String canal, Instant agora) {
        this.id = id;
        this.hospedeEmail = hospedeEmail;
        this.canal = canal;
        this.criadoEm = agora;
        this.atualizadoEm = agora;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getHospedeEmail() { return hospedeEmail; }
    public void setHospedeEmail(String hospedeEmail) { this.hospedeEmail = hospedeEmail; }
    public String getCanal() { return canal; }
    public void setCanal(String canal) { this.canal = canal; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
    public Instant getAtualizadoEm() { return atualizadoEm; }
    public void setAtualizadoEm(Instant atualizadoEm) { this.atualizadoEm = atualizadoEm; }
}
