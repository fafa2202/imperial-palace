package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * Leitura de uma notificação GERAL por uma conta: a notificação geral é
 * uma só para todos, mas "lida" é por pessoa — marcar como lida não pode
 * apagar o sino dos outros hóspedes.
 */
@Entity
@Table(name = "notificacoes_leituras",
        uniqueConstraints = @UniqueConstraint(name = "uk_notif_leitura",
                columnNames = {"conta_email", "notificacao_id"}))
public class NotificacaoLeitura {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conta_email")
    private String contaEmail;

    @Column(name = "notificacao_id")
    private Long notificacaoId;

    private Instant lidaEm;

    public NotificacaoLeitura() {}

    public NotificacaoLeitura(String contaEmail, Long notificacaoId, Instant lidaEm) {
        this.contaEmail = contaEmail;
        this.notificacaoId = notificacaoId;
        this.lidaEm = lidaEm;
    }

    public Long getId() { return id; }
    public String getContaEmail() { return contaEmail; }
    public Long getNotificacaoId() { return notificacaoId; }
    public Instant getLidaEm() { return lidaEm; }
}
