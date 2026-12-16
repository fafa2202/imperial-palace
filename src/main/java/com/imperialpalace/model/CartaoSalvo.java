package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;

/**
 * Cartão salvo do hóspede. Guarda SÓ bandeira, últimos 4 dígitos, nome do
 * titular e validade — nunca o número completo nem o CVV. No modo Asaas,
 * guarda também o token do cartão (creditCardToken), que só vale junto com
 * a chave da API do Asaas e serve para pagar sem digitar o número.
 */
@Entity
@Table(name = "cartoes_salvos")
public class CartaoSalvo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String contaEmail;

    /** Visa, Mastercard, Amex... */
    private String bandeira;

    private String ultimos4;

    private String nomeTitular;

    /** MM/AA. */
    private String validade;

    /** Token do cartão no Asaas (creditCardToken) — null no modo demonstração. */
    private String tokenAsaas;

    private Instant criadoEm;

    @Version
    private Long version;

    public CartaoSalvo() {}

    public CartaoSalvo(String contaEmail, String bandeira, String ultimos4,
                       String nomeTitular, String validade, Instant criadoEm) {
        this.contaEmail = contaEmail;
        this.bandeira = bandeira;
        this.ultimos4 = ultimos4;
        this.nomeTitular = nomeTitular;
        this.validade = validade;
        this.criadoEm = criadoEm;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getContaEmail() { return contaEmail; }
    public void setContaEmail(String contaEmail) { this.contaEmail = contaEmail; }
    public String getBandeira() { return bandeira; }
    public void setBandeira(String bandeira) { this.bandeira = bandeira; }
    public String getUltimos4() { return ultimos4; }
    public void setUltimos4(String ultimos4) { this.ultimos4 = ultimos4; }
    public String getNomeTitular() { return nomeTitular; }
    public void setNomeTitular(String nomeTitular) { this.nomeTitular = nomeTitular; }
    public String getValidade() { return validade; }
    public void setValidade(String validade) { this.validade = validade; }
    @JsonIgnore
    public String getTokenAsaas() { return tokenAsaas; }
    public void setTokenAsaas(String tokenAsaas) { this.tokenAsaas = tokenAsaas; }
    public Instant getCriadoEm() { return criadoEm; }
    @JsonIgnore
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
}
