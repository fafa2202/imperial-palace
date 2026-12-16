package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Gatilho automático para a equipe: camareira, mensageiro ou recepção. */
@Entity
@Table(name = "alertas")
public class Alerta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Para quem: camareira, mensageiro, recepcao, spa, concierge... */
    private String para;

    /** Reserva que gerou o alerta (ex.: adicional pago) — nulo nos demais. */
    private String reservaId;

    @jakarta.persistence.Column(length = 2000)
    private String mensagem;

    private Instant quando;

    public Alerta() {}

    public Alerta(String para, String mensagem, Instant quando) {
        this.para = para;
        this.mensagem = mensagem;
        this.quando = quando;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPara() { return para; }
    public void setPara(String para) { this.para = para; }
    public String getReservaId() { return reservaId; }
    public void setReservaId(String reservaId) { this.reservaId = reservaId; }
    public String getMensagem() { return mensagem; }
    public void setMensagem(String mensagem) { this.mensagem = mensagem; }
    public Instant getQuando() { return quando; }
    public void setQuando(Instant quando) { this.quando = quando; }

    /** Acessores no estilo do modelo antigo. */
    public String para() { return para; }
    public String mensagem() { return mensagem; }
    public Instant quando() { return quando; }
}
