package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Trilha de auditoria (história 3): toda alteração crítica do sistema
 * gera um registro com quem fez, o que fez, sobre o quê, valor anterior
 * e novo (quando aplicável) e quando. Só Gerente Geral e Proprietário
 * veem o log completo.
 */
@Entity
@Table(name = "auditorias")
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Instant quando;

    /** E-mail de quem fez a ação. */
    private String usuario;

    /** Cargo de quem fez a ação. */
    private String cargo;

    /** Ação: CANCELAMENTO, NO_SHOW, MUDANCA_TARIFA, DESCONTO, CHECKIN,
     *  CHECKIN_ONLINE, CHECKOUT, CHECKOUT_DIGITAL, MANUTENCAO_INICIO,
     *  MANUTENCAO_FIM, LIMPEZA_CONCLUIDA, POLITICA_CANCELAMENTO,
     *  ALTERACAO_DATAS, PAINEL_ADMIN. */
    private String acao;

    /** Entidade afetada: "reserva:abc123", "quarto:402", "politica-cancelamento". */
    private String entidade;

    @Column(length = 1000)
    private String valorAnterior;

    @Column(length = 1000)
    private String valorNovo;

    @Column(length = 2000)
    private String detalhes;

    public Auditoria() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Instant getQuando() { return quando; }
    public void setQuando(Instant quando) { this.quando = quando; }
    public String getUsuario() { return usuario; }
    public void setUsuario(String usuario) { this.usuario = usuario; }
    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }
    public String getAcao() { return acao; }
    public void setAcao(String acao) { this.acao = acao; }
    public String getEntidade() { return entidade; }
    public void setEntidade(String entidade) { this.entidade = entidade; }
    public String getValorAnterior() { return valorAnterior; }
    public void setValorAnterior(String valorAnterior) { this.valorAnterior = valorAnterior; }
    public String getValorNovo() { return valorNovo; }
    public void setValorNovo(String valorNovo) { this.valorNovo = valorNovo; }
    public String getDetalhes() { return detalhes; }
    public void setDetalhes(String detalhes) { this.detalhes = detalhes; }
}
