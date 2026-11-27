package com.imperialpalace.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Reserva do hotel. O status é a fonte da verdade para todas as regras:
 * TRAVADA (15 min) -> AGUARDANDO_PIX (30 min) ou PAGA -> CONCLUIDA / CANCELADA.
 * CHECKIN_BLOQUEADO = trava de calote (cartão recusado ou PIX pendente).
 *
 * Preço: diárias com desconto do plano e de pontos, + taxa de serviço de 10%
 * sobre as diárias com desconto, + consumos do extrato.
 */
@Entity
@Table(name = "reservas")
public class Reserva {

    public enum Status {
        TRAVADA, AGUARDANDO_PIX, PAGA, CHECKIN_BLOQUEADO, CANCELADA, CONCLUIDA
    }

    /** Taxa de serviço sobre as diárias com desconto (10%). */
    public static final BigDecimal TAXA_SERVICO = new BigDecimal("0.10");

    @Id
    private String id;

    /** E-mail da conta do hóspede (pode ser nulo em reservas de demonstração sem login). */
    private String contaEmail;

    private int quartoNumero;

    private String hospedeNome;

    private LocalDate checkin;

    private LocalDate checkout;

    private BigDecimal diaria;

    @Enumerated(EnumType.STRING)
    private Status status;

    private Instant travaExpiraEm;

    private Instant pixExpiraEm;

    @Column(length = 2000)
    private String pixCopiaCola;

    /** Código da chave digital, gerado no pagamento aprovado. */
    private String chaveDigital;

    private Instant chaveLiberadaEm;

    /** A chave só pode abrir depois do check-in online e das 11h do dia da chegada. */
    private boolean chaveLiberada = false;

    private String pagoCom;

    private Integer parcelas;

    private String motivoBloqueio;

    /** Plano aplicado na reserva: ESSENCIAL, PLUS ou PREMIUM. */
    private String plano = "ESSENCIAL";

    /** Desconto do plano nas diárias (R$). */
    private BigDecimal descontoPlano = BigDecimal.ZERO;

    /** Desconto de pontos do Clube Imperial nas diárias (R$). */
    private BigDecimal descontoPontos = BigDecimal.ZERO;

    /** Pontos usados para o desconto (múltiplo de 1.000). */
    private long pontosUsados = 0;

    /** Valor efetivamente pago na confirmação (diárias com desconto + taxa). */
    private BigDecimal valorPago = BigDecimal.ZERO;

    // ---- check-in online ----
    private boolean checkinFeito = false;

    private Instant checkinFeitoEm;

    /** CPF (11 dígitos) ou passaporte. */
    private String documento;

    /** CPF ou PASSAPORTE. */
    private String documentoTipo;

    private String telefone;

    private String endereco;

    @Column(length = 2000)
    private String acompanhantesJson;

    @Column(length = 2000)
    private String pedidosEspeciais;

    private String horaChegadaPrevista;

    // ---- check-out digital ----
    private boolean checkoutFeito = false;

    private String reciboNumero;

    private Integer avaliacaoNota;

    @Column(length = 2000)
    private String avaliacaoComentario;

    private boolean lateCheckout = false;

    // ---- Clube Imperial ----
    /** Pontos creditados no check-in online (sobre o valor pago). */
    private long pontosCreditadosBase = 0;

    /** Pontos creditados no check-out (complemento do consumo). */
    private long pontosCreditadosConsumo = 0;

    private Instant criadoEm;

    @OneToMany(mappedBy = "reserva", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private List<Consumo> consumos = new ArrayList<>();

    public Reserva() {}

    public Reserva(int quartoNumero, String hospedeNome, LocalDate checkin,
                   LocalDate checkout, BigDecimal diaria, Instant agora) {
        this.id = UUID.randomUUID().toString().substring(0, 8);
        this.quartoNumero = quartoNumero;
        this.hospedeNome = hospedeNome;
        this.checkin = checkin;
        this.checkout = checkout;
        this.diaria = diaria;
        this.status = Status.TRAVADA;
        this.criadoEm = agora;
    }

    public String getHospedeId() { return id; }

    public long diarias() {
        return Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(checkin, checkout));
    }

    public BigDecimal totalDiarias() {
        return diaria.multiply(BigDecimal.valueOf(diarias()));
    }

    /** Diárias depois dos descontos de plano e de pontos. */
    public BigDecimal subtotalDiarias() {
        BigDecimal subtotal = totalDiarias()
                .subtract(descontoPlano == null ? BigDecimal.ZERO : descontoPlano)
                .subtract(descontoPontos == null ? BigDecimal.ZERO : descontoPontos);
        return subtotal.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** Taxa de serviço de 10% sobre as diárias com desconto. */
    public BigDecimal taxaServico() {
        return subtotalDiarias().multiply(TAXA_SERVICO).setScale(2, RoundingMode.HALF_UP);
    }

    /** O que é cobrado no pagamento: diárias com desconto + taxa. */
    public BigDecimal totalAPagar() {
        return subtotalDiarias().add(taxaServico()).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal totalConsumos() {
        return consumos.stream().map(Consumo::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Total geral do extrato: diárias com desconto + taxa + consumos. */
    public BigDecimal totalGeral() {
        return totalAPagar().add(totalConsumos()).setScale(2, RoundingMode.HALF_UP);
    }

    /** Quanto ainda falta pagar (total geral − o que já foi pago). */
    public BigDecimal saldoRestante() {
        return totalGeral().subtract(valorPago == null ? BigDecimal.ZERO : valorPago)
                .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    public boolean isPago() {
        return status == Status.PAGA || status == Status.CONCLUIDA;
    }

    // getters / setters usados pelo service e pelo Jackson
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getContaEmail() { return contaEmail; }
    public void setContaEmail(String contaEmail) { this.contaEmail = contaEmail; }
    public int getQuartoNumero() { return quartoNumero; }
    public void setQuartoNumero(int quartoNumero) { this.quartoNumero = quartoNumero; }
    public String getHospedeNome() { return hospedeNome; }
    public void setHospedeNome(String hospedeNome) { this.hospedeNome = hospedeNome; }
    public LocalDate getCheckin() { return checkin; }
    public void setCheckin(LocalDate checkin) { this.checkin = checkin; }
    public LocalDate getCheckout() { return checkout; }
    public void setCheckout(LocalDate checkout) { this.checkout = checkout; }
    public BigDecimal getDiaria() { return diaria; }
    public void setDiaria(BigDecimal diaria) { this.diaria = diaria; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public Instant getTravaExpiraEm() { return travaExpiraEm; }
    public void setTravaExpiraEm(Instant travaExpiraEm) { this.travaExpiraEm = travaExpiraEm; }
    public Instant getPixExpiraEm() { return pixExpiraEm; }
    public void setPixExpiraEm(Instant pixExpiraEm) { this.pixExpiraEm = pixExpiraEm; }
    public String getPixCopiaCola() { return pixCopiaCola; }
    public void setPixCopiaCola(String pixCopiaCola) { this.pixCopiaCola = pixCopiaCola; }
    public String getChaveDigital() { return chaveDigital; }
    public void setChaveDigital(String chaveDigital) { this.chaveDigital = chaveDigital; }
    public Instant getChaveLiberadaEm() { return chaveLiberadaEm; }
    public void setChaveLiberadaEm(Instant chaveLiberadaEm) { this.chaveLiberadaEm = chaveLiberadaEm; }
    public boolean isChaveLiberada() { return chaveLiberada; }
    public void setChaveLiberada(boolean chaveLiberada) { this.chaveLiberada = chaveLiberada; }
    public String getPagoCom() { return pagoCom; }
    public void setPagoCom(String pagoCom) { this.pagoCom = pagoCom; }
    public Integer getParcelas() { return parcelas; }
    public void setParcelas(Integer parcelas) { this.parcelas = parcelas; }
    public String getMotivoBloqueio() { return motivoBloqueio; }
    public void setMotivoBloqueio(String motivoBloqueio) { this.motivoBloqueio = motivoBloqueio; }
    public String getPlano() { return plano; }
    public void setPlano(String plano) { this.plano = plano; }
    public BigDecimal getDescontoPlano() { return descontoPlano; }
    public void setDescontoPlano(BigDecimal descontoPlano) { this.descontoPlano = descontoPlano; }
    public BigDecimal getDescontoPontos() { return descontoPontos; }
    public void setDescontoPontos(BigDecimal descontoPontos) { this.descontoPontos = descontoPontos; }
    public long getPontosUsados() { return pontosUsados; }
    public void setPontosUsados(long pontosUsados) { this.pontosUsados = pontosUsados; }
    public BigDecimal getValorPago() { return valorPago; }
    public void setValorPago(BigDecimal valorPago) { this.valorPago = valorPago; }
    public boolean isCheckinFeito() { return checkinFeito; }
    public void setCheckinFeito(boolean checkinFeito) { this.checkinFeito = checkinFeito; }
    public Instant getCheckinFeitoEm() { return checkinFeitoEm; }
    public void setCheckinFeitoEm(Instant checkinFeitoEm) { this.checkinFeitoEm = checkinFeitoEm; }
    public String getDocumento() { return documento; }
    public void setDocumento(String documento) { this.documento = documento; }
    public String getDocumentoTipo() { return documentoTipo; }
    public void setDocumentoTipo(String documentoTipo) { this.documentoTipo = documentoTipo; }
    public String getTelefone() { return telefone; }
    public void setTelefone(String telefone) { this.telefone = telefone; }
    public String getEndereco() { return endereco; }
    public void setEndereco(String endereco) { this.endereco = endereco; }
    public String getAcompanhantesJson() { return acompanhantesJson; }
    public void setAcompanhantesJson(String acompanhantesJson) { this.acompanhantesJson = acompanhantesJson; }
    public String getPedidosEspeciais() { return pedidosEspeciais; }
    public void setPedidosEspeciais(String pedidosEspeciais) { this.pedidosEspeciais = pedidosEspeciais; }
    public String getHoraChegadaPrevista() { return horaChegadaPrevista; }
    public void setHoraChegadaPrevista(String horaChegadaPrevista) { this.horaChegadaPrevista = horaChegadaPrevista; }
    public boolean isCheckoutFeito() { return checkoutFeito; }
    public void setCheckoutFeito(boolean checkoutFeito) { this.checkoutFeito = checkoutFeito; }
    public String getReciboNumero() { return reciboNumero; }
    public void setReciboNumero(String reciboNumero) { this.reciboNumero = reciboNumero; }
    public Integer getAvaliacaoNota() { return avaliacaoNota; }
    public void setAvaliacaoNota(Integer avaliacaoNota) { this.avaliacaoNota = avaliacaoNota; }
    public String getAvaliacaoComentario() { return avaliacaoComentario; }
    public void setAvaliacaoComentario(String avaliacaoComentario) { this.avaliacaoComentario = avaliacaoComentario; }
    public boolean isLateCheckout() { return lateCheckout; }
    public void setLateCheckout(boolean lateCheckout) { this.lateCheckout = lateCheckout; }
    public long getPontosCreditadosBase() { return pontosCreditadosBase; }
    public void setPontosCreditadosBase(long pontosCreditadosBase) { this.pontosCreditadosBase = pontosCreditadosBase; }
    public long getPontosCreditadosConsumo() { return pontosCreditadosConsumo; }
    public void setPontosCreditadosConsumo(long pontosCreditadosConsumo) { this.pontosCreditadosConsumo = pontosCreditadosConsumo; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
    public List<Consumo> getConsumos() { return consumos; }
    public void setConsumos(List<Consumo> consumos) { this.consumos = consumos; }

    @JsonIgnore
    public void addConsumo(Consumo consumo) {
        consumo.setReserva(this);
        consumos.add(consumo);
    }
}
