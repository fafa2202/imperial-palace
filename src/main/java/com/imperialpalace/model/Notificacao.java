package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Notificação do sino: descontos, novidades do hotel e avisos da estadia.
 * destinatario = "GERAL" (todo mundo vê) ou o e-mail de uma conta.
 */
@Entity
@Table(name = "notificacoes")
public class Notificacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String destinatario;

    private String titulo;

    @Column(length = 2000)
    private String mensagem;

    /** desconto, novidade, estadia, checkin, checkout, chave, alerta. */
    private String tipo;

    private boolean lida = false;

    private Instant criadoEm;

    public Notificacao() {}

    public Notificacao(String destinatario, String titulo, String mensagem, String tipo, Instant criadoEm) {
        this.destinatario = destinatario;
        this.titulo = titulo;
        this.mensagem = mensagem;
        this.tipo = tipo;
        this.criadoEm = criadoEm;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getDestinatario() { return destinatario; }
    public void setDestinatario(String destinatario) { this.destinatario = destinatario; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getMensagem() { return mensagem; }
    public void setMensagem(String mensagem) { this.mensagem = mensagem; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public boolean isLida() { return lida; }
    public void setLida(boolean lida) { this.lida = lida; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
}
