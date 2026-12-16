package com.imperialpalace.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/** Um quarto exato do hotel — o hóspede escolhe o número no mapa, não só o tipo. */
@Entity
@Table(name = "quartos")
public class Quarto {

    @Id
    private int numero;

    /** Standard, Deluxe, Família, Suíte Executiva ou Suíte Master
     *  (101/102 são de apoio, tipo "Apoio", fora da venda). */
    private String tipo;

    /**
     * Quarto vendável ao hóspede. Nulo/true = vendável (padrão histórico);
     * false = quarto de apoio fora da venda (101/102) — nunca aparece como
     * disponível, não aceita reserva e não entra na taxa de ocupação.
     */
    private Boolean vendavel;

    private String nome;

    private String descricao;

    private String vista;

    private int capacidade;

    private int metragemM2;

    private BigDecimal diaria;

    private String foto;

    /**
     * Desconto manual na diária, em % (0–30), aplicado pelo Gerente Geral
     * (outros cargos de liderança, no máximo 15%). Nulo = sem desconto.
     * O preço com desconto é o que aparece no mapa e vale na reserva.
     */
    private Integer descontoPercentual;

    /**
     * Ciclo de limpeza: depois do check-out o quarto entra em
     * "Aguardando Limpeza" e fica bloqueado para novas reservas imediatas
     * até a Governança marcar a limpeza como concluída.
     */
    private Boolean emLimpeza;

    /** Quando o check-out colocou o quarto em limpeza. */
    private Instant limpezaDesde;

    /** Reserva cujo check-out gerou a limpeza pendente. */
    private String limpezaReservaId;

    /** Quem marcou a limpeza como concluída (cargo + usuário). */
    private String limpezaMarcadaPor;

    /** Quando a limpeza foi marcada como concluída. */
    private Instant limpezaConcluidaEm;

    // ---- manutenção (história 2) ----
    /** Quarto em manutenção: não aparece como disponível e não aceita novas reservas. */
    private Boolean emManutencao;

    /** Motivo da manutenção (opcional, informado por quem bloqueou). */
    private String manutencaoMotivo;

    /** Quando o quarto entrou em manutenção. */
    private Instant manutencaoDesde;

    /** Quem colocou o quarto em manutenção (cargo + usuário). */
    private String manutencaoPor;

    /** Até quando a manutenção bloqueia novas reservas (previsão de liberação). */
    private java.time.LocalDate manutencaoAte;

    /** Quando a última manutenção foi encerrada (histórico não é apagado). */
    private Instant manutencaoEncerradaEm;

    @Version
    private Long version;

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
    public boolean isVendavel() { return !Boolean.FALSE.equals(vendavel); }
    public Boolean getVendavel() { return vendavel; }
    public void setVendavel(Boolean vendavel) { this.vendavel = vendavel; }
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

    public int getDescontoPercentual() { return descontoPercentual == null ? 0 : descontoPercentual; }
    public void setDescontoPercentual(Integer descontoPercentual) { this.descontoPercentual = descontoPercentual; }

    /** Diária com o desconto manual aplicado (a que vale no mapa e na reserva). */
    public BigDecimal diariaEfetiva() {
        if (diaria == null) return BigDecimal.ZERO;
        int desconto = getDescontoPercentual();
        if (desconto <= 0) return diaria;
        return diaria.multiply(BigDecimal.valueOf(100 - desconto))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /** Jackson: o preço com desconto vai no JSON como "diariaEfetiva". */
    public BigDecimal getDiariaEfetiva() { return diariaEfetiva(); }

    public boolean isEmLimpeza() { return Boolean.TRUE.equals(emLimpeza); }
    public void setEmLimpeza(Boolean emLimpeza) { this.emLimpeza = emLimpeza; }
    public Instant getLimpezaDesde() { return limpezaDesde; }
    public void setLimpezaDesde(Instant limpezaDesde) { this.limpezaDesde = limpezaDesde; }
    public String getLimpezaReservaId() { return limpezaReservaId; }
    public void setLimpezaReservaId(String limpezaReservaId) { this.limpezaReservaId = limpezaReservaId; }
    public String getLimpezaMarcadaPor() { return limpezaMarcadaPor; }
    public void setLimpezaMarcadaPor(String limpezaMarcadaPor) { this.limpezaMarcadaPor = limpezaMarcadaPor; }
    public Instant getLimpezaConcluidaEm() { return limpezaConcluidaEm; }
    public void setLimpezaConcluidaEm(Instant limpezaConcluidaEm) { this.limpezaConcluidaEm = limpezaConcluidaEm; }
    public boolean isEmManutencao() { return Boolean.TRUE.equals(emManutencao); }
    public void setEmManutencao(Boolean emManutencao) { this.emManutencao = emManutencao; }
    public String getManutencaoMotivo() { return manutencaoMotivo; }
    public void setManutencaoMotivo(String manutencaoMotivo) { this.manutencaoMotivo = manutencaoMotivo; }
    public Instant getManutencaoDesde() { return manutencaoDesde; }
    public void setManutencaoDesde(Instant manutencaoDesde) { this.manutencaoDesde = manutencaoDesde; }
    public String getManutencaoPor() { return manutencaoPor; }
    public void setManutencaoPor(String manutencaoPor) { this.manutencaoPor = manutencaoPor; }

    public java.time.LocalDate getManutencaoAte() { return manutencaoAte; }
    public void setManutencaoAte(java.time.LocalDate manutencaoAte) { this.manutencaoAte = manutencaoAte; }
    public Instant getManutencaoEncerradaEm() { return manutencaoEncerradaEm; }
    public void setManutencaoEncerradaEm(Instant v) { this.manutencaoEncerradaEm = v; }
    @JsonIgnore
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    /** Acessores no estilo do modelo antigo (usados pelo service). */
    public int numero() { return numero; }
    public BigDecimal diaria() { return diaria; }
    public String tipo() { return tipo; }
}
