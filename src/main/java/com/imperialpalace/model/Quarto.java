package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** Um quarto exato do hotel — o hóspede escolhe o número no mapa, não só o tipo. */
@Entity
@Table(name = "quartos")
public class Quarto {

    @Id
    private int numero;

    /** Deluxe, Vista Piscina, Imperial ou Suíte Família. */
    private String tipo;

    private String nome;

    private String descricao;

    private String vista;

    private int capacidade;

    private int metragemM2;

    private BigDecimal diaria;

    private String foto;

    public Quarto() {}

    public Quarto(int numero, String tipo, String nome, String descricao,
                  String vista, int capacidade, int metragemM2,
                  BigDecimal diaria, String foto) {
        this.numero = numero;
        this.tipo = tipo;
        this.nome = nome;
        this.descricao = descricao;
        this.vista = vista;
        this.capacidade = capacidade;
        this.metragemM2 = metragemM2;
        this.diaria = diaria;
        this.foto = foto;
    }

    public int getNumero() { return numero; }
    public void setNumero(int numero) { this.numero = numero; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }
    public String getVista() { return vista; }
    public void setVista(String vista) { this.vista = vista; }
    public int getCapacidade() { return capacidade; }
    public void setCapacidade(int capacidade) { this.capacidade = capacidade; }
    public int getMetragemM2() { return metragemM2; }
    public void setMetragemM2(int metragemM2) { this.metragemM2 = metragemM2; }
    public BigDecimal getDiaria() { return diaria; }
    public void setDiaria(BigDecimal diaria) { this.diaria = diaria; }
    public String getFoto() { return foto; }
    public void setFoto(String foto) { this.foto = foto; }

    /** Acessores no estilo do modelo antigo (usados pelo service). */
    public int numero() { return numero; }
    public BigDecimal diaria() { return diaria; }
    public String tipo() { return tipo; }
}
