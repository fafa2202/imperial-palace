package com.imperialpalace.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Reserva do hotel. O status é a fonte da verdade para todas as regras:
 * TRAVADA (15 min) -> AGUARDANDO_PIX (30 min) ou PAGA -> CONCLUIDA / CANCELADA / NO_SHOW.
 * CHECKIN_BLOQUEADO = trava de calote (cartão recusado ou PIX pendente).
 *
 * Preço: diárias com desconto do plano e de pontos, + taxa de serviço de 10%
 * sobre as diárias com desconto, + consumos do extrato.
 */
@Entity
@Table(name = "reservas")
public class Reserva {

    public enum Status {
        TRAVADA, AGUARDANDO_PIX, PAGA, CHECKIN_BLOQUEADO, CANCELADA, CONCLUIDA,
        /** Hóspede não compareceu no check-in: quarto liberado, multa de cancelamento tardio aplicada. */
        NO_SHOW
    }

    /** Taxa de serviço sobre as diárias com desconto (10%). */
    public static final BigDecimal TAXA_SERVICO = new BigDecimal("0.10");

    @Id
    private String id;

    /** Trava otimista: duas gravações simultâneas da mesma reserva não se sobrescrevem. */
    @Version
    private Long version;

    /** E-mail da conta do hóspede (pode ser nulo em reservas de demonstração sem login). */
    private String contaEmail;

    private int quartoNumero;

    @Column(length = 120)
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

    /** Id da cobrança no provedor real (Asaas "pay_...") — para confirmar por polling/webhook. */
    private String pagamentoExternoId;

    /** Imagem do QR Code do PIX (base64, sem prefixo) devolvida pelo Asaas. */
    @Lob
    private String pixQrCodeImagem;

    /** Id da cobrança da diferença no Asaas. */
    private String pixDiferencaExternoId;

    /** Imagem do QR Code do PIX da diferença (base64, sem prefixo). */
    @Lob
    private String pixDiferencaQrCodeImagem;

    /** Id da cobrança do saldo (quitar saldo / check-out) no Asaas. */
    private String pagamentoSaldoExternoId;

    /** Código da chave digital, gerado no pagamento aprovado. */
    private String chaveDigital;

    private Instant chaveLiberadaEm;

    /** A chave digital expira no dia do check-out (14h, horário do hotel). */
    private Instant chaveExpiraEm;

    /** A chave só pode abrir depois do check-in online e das 11h do dia da chegada. */
    private boolean chaveLiberada = false;

    @Column(length = 1000)
    private String pagoCom;

    private Integer parcelas;

    @Column(length = 1000)
    private String motivoBloqueio;

    /** Plano aplicado na reserva: ESSENCIAL, PLUS ou PREMIUM. */
    private String plano = "ESSENCIAL";

    /** Desconto do plano nas diárias (R$). */
    private BigDecimal descontoPlano = BigDecimal.ZERO;

    /** Desconto de pontos do Clube Imperial nas diárias (R$). */
    private BigDecimal descontoPontos = BigDecimal.ZERO;

    /** Desconto do cupom promocional nas diárias (R$), após o desconto do plano. */
    private BigDecimal descontoCupom = BigDecimal.ZERO;

    /** Código do cupom aplicado (ex.: BEMVINDO10), vazio quando nenhum. */
    private String cupomCodigo;

    /** O uso do cupom já foi contabilizado no pagamento (só conta uma vez). */
    private boolean cupomUsoContabilizado = false;

    /** Preço travado de cada noite (diária base × fim de semana/temporada).
     *  Vazio em reservas antigas — aí vale diária × noites (compatibilidade). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "reserva_precos_noite", joinColumns = @JoinColumn(name = "reserva_id"))
    @OrderBy("data")
    private List<PrecoNoite> precosNoite = new ArrayList<>();

    /** Pontos usados para o desconto (múltiplo de 1.000). */
    private long pontosUsados = 0;

    /** Valor efetivamente pago na confirmação (diárias com desconto + taxa). */
    private BigDecimal valorPago = BigDecimal.ZERO;

    // ---- política de cancelamento / no-show (história 1) ----
    /** Multa aplicada no cancelamento tardio ou no No-Show (R$ 0 quando gratuito). */
    private BigDecimal multaCancelamento = BigDecimal.ZERO;

    /** Valor líquido devolvido/registrado como reembolso (total pago − multa). */
    private BigDecimal reembolsoRegistrado = BigDecimal.ZERO;

    /** Reembolso que o provedor ainda não confirmou (fica pendente p/ a equipe). */
    private BigDecimal reembolsoPendente = BigDecimal.ZERO;

    /** Os pontos usados no desconto já foram debitados (só debita uma vez). */
    private boolean pontosDebitados = false;

    /** Valor sobre o qual os pontos-base já foram creditados no check-in. */
    private BigDecimal valorBasePontosCreditada;

    /** O complemento de pontos do check-out já foi creditado (só uma vez). */
    private boolean pontosComplementoCreditado = false;

    /** Quando a reserva foi cancelada ou marcada como No-Show. */
    private Instant canceladoEm;

    /** Quando a reserva foi marcada como No-Show. */
    private Instant noShowEm;

    /** Quem marcou o No-Show (cargo + usuário). */
    private String noShowPor;

    // ---- adicionais da reserva (história 2) ----
    /** Preços dos adicionais — calculados NO SERVIDOR, nunca no cliente. */
    public static final BigDecimal PRECO_ADICIONAL_SPA = new BigDecimal("150.00");
    public static final BigDecimal PRECO_ADICIONAL_TRANSFER = new BigDecimal("180.00");
    public static final BigDecimal PRECO_ADICIONAL_CAFE = new BigDecimal("45.00");

    /** Hóspedes da reserva (o café é R$ 45 por pessoa, por diária).
     *  Integer anulável: o banco antigo não tem a coluna e o Hibernate
     *  (ddl-auto=update) não consegue criar NOT NULL com linhas antigas;
     *  o getter devolve 2 quando é nulo. */
    private Integer hospedes = 2;

    /** Massagem / sessão de spa (50 min, 1 sessão): R$ 150 por estadia. */
    private Boolean adicionalSpa = false;

    /** Transfer aeroporto ↔ hotel (ida e volta): R$ 180 por estadia. */
    private Boolean adicionalTransfer = false;

    /** Café da manhã no quarto: R$ 45 por pessoa, por diária. */
    private Boolean adicionalCafe = false;

    /** Diferença a pagar depois de alterar as datas para um período mais caro. */
    private BigDecimal diferencaPendente = BigDecimal.ZERO;

    /** Crédito no extrato depois de alterar as datas para um período mais barato. */
    private BigDecimal creditoAlteracao = BigDecimal.ZERO;

    /** PIX da diferença (alteração de datas): a reserva continua PAGA. */
    private String pixDiferencaCopiaCola;

    private Instant pixDiferencaExpiraEm;

    // ---- check-in online ----
    private boolean checkinFeito = false;

    /** Check-in registrado pela Recepção (sem o formulário online).
     *  Não credita pontos do Clube Imperial nem libera a chave — isso
     *  continua sendo do check-in online — mas a reserva passa a contar
     *  como HOSPEDADA (consumos, realocação e chave continuam valendo). */
    private boolean checkinRecepcaoFeito = false;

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
        this.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        this.quartoNumero = quartoNumero;
        this.hospedeNome = hospedeNome;
        this.checkin = checkin;
        this.checkout = checkout;
        this.diaria = diaria;
        this.status = Status.TRAVADA;
        this.criadoEm = agora;
    }

    public String getHospedeId() { return id; }
    @JsonIgnore
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public Instant getChaveExpiraEm() { return chaveExpiraEm; }
    public void setChaveExpiraEm(Instant chaveExpiraEm) { this.chaveExpiraEm = chaveExpiraEm; }
    public BigDecimal getReembolsoPendente() { return reembolsoPendente == null ? BigDecimal.ZERO : reembolsoPendente; }
    public void setReembolsoPendente(BigDecimal reembolsoPendente) { this.reembolsoPendente = reembolsoPendente; }
    public boolean isPontosDebitados() { return pontosDebitados; }
    public void setPontosDebitados(boolean pontosDebitados) { this.pontosDebitados = pontosDebitados; }
    public BigDecimal getValorBasePontosCreditada() { return valorBasePontosCreditada; }
    public void setValorBasePontosCreditada(BigDecimal v) { this.valorBasePontosCreditada = v; }
    public boolean isPontosComplementoCreditado() { return pontosComplementoCreditado; }
    public void setPontosComplementoCreditado(boolean v) { this.pontosComplementoCreditado = v; }

    public long diarias() {
        return Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(checkin, checkout));
    }

    /** Total das diárias: soma dos preços travados por noite; reservas
     *  antigas, sem detalhamento, usam diária × noites (compatibilidade). */
    public BigDecimal totalDiarias() {
        if (precosNoite != null && !precosNoite.isEmpty()) {
            return precosNoite.stream().map(PrecoNoite::getValor)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
        }
        return diaria.multiply(BigDecimal.valueOf(diarias()));
    }

    /** Diárias depois dos descontos de plano, de pontos e de cupom. */
    public BigDecimal subtotalDiarias() {
        BigDecimal subtotal = totalDiarias()
                .subtract(descontoPlano == null ? BigDecimal.ZERO : descontoPlano)
                .subtract(descontoPontos == null ? BigDecimal.ZERO : descontoPontos)
                .subtract(descontoCupom == null ? BigDecimal.ZERO : descontoCupom);
        return subtotal.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** Detalhamento por noite, ordenado por data, para a revisão e o extrato. */
    @JsonIgnore
    public java.util.List<java.util.Map<String, Object>> precosNoiteView() {
        java.util.List<java.util.Map<String, Object>> out = new ArrayList<>();
        if (precosNoite == null) return out;
        java.util.List<PrecoNoite> ordenadas = new ArrayList<>(precosNoite);
        ordenadas.sort(java.util.Comparator.comparing(PrecoNoite::getData));
        for (PrecoNoite p : ordenadas) {
            out.add(java.util.Map.of("data", p.getData().toString(), "valor", p.getValor()));
        }
        return out;
    }

    /** Reserva hospedada: paga E com check-in feito (online ou na recepção). */
    @JsonIgnore
    public boolean isHospedada() {
        return status == Status.PAGA && (checkinFeito || checkinRecepcaoFeito);
    }

    /** Taxa de serviço de 10% sobre as diárias com desconto. */
    public BigDecimal taxaServico() {
        return subtotalDiarias().multiply(TAXA_SERVICO).setScale(2, RoundingMode.HALF_UP);
    }

    /** O que é cobrado no pagamento: diárias com desconto + taxa + adicionais. */
    public BigDecimal totalAPagar() {
        return subtotalDiarias().add(taxaServico()).add(totalAdicionais())
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** Total dos adicionais: spa (R$ 150/estadia) + transfer (R$ 180/estadia)
     *  + café (R$ 45 por pessoa, por diária). A taxa de 10% NÃO incide aqui. */
    public BigDecimal totalAdicionais() {
        BigDecimal total = BigDecimal.ZERO;
        if (isAdicionalSpa()) {
            total = total.add(PRECO_ADICIONAL_SPA);
        }
        if (isAdicionalTransfer()) {
            total = total.add(PRECO_ADICIONAL_TRANSFER);
        }
        if (isAdicionalCafe()) {
            total = total.add(PRECO_ADICIONAL_CAFE
                    .multiply(BigDecimal.valueOf(getHospedes()))
                    .multiply(BigDecimal.valueOf(diarias())));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /** Linhas dos adicionais para o extrato e para "Minha estadia". */
    public java.util.List<java.util.Map<String, Object>> adicionais() {
        java.util.List<java.util.Map<String, Object>> lista = new ArrayList<>();
        if (isAdicionalSpa()) {
            lista.add(java.util.Map.of(
                    "codigo", "SPA",
                    "descricao", "Massagem / sessão de spa (50 min, 1 sessão)",
                    "precoUnitario", PRECO_ADICIONAL_SPA,
                    "quantidade", 1,
                    "valor", PRECO_ADICIONAL_SPA));
        }
        if (isAdicionalTransfer()) {
            lista.add(java.util.Map.of(
                    "codigo", "TRANSFER",
                    "descricao", "Transfer aeroporto ↔ hotel (ida e volta)",
                    "precoUnitario", PRECO_ADICIONAL_TRANSFER,
                    "quantidade", 1,
                    "valor", PRECO_ADICIONAL_TRANSFER));
        }
        if (isAdicionalCafe()) {
            long noites = diarias();
            int pessoas = getHospedes();
            BigDecimal valor = PRECO_ADICIONAL_CAFE
                    .multiply(BigDecimal.valueOf(pessoas))
                    .multiply(BigDecimal.valueOf(noites))
                    .setScale(2, RoundingMode.HALF_UP);
            lista.add(java.util.Map.of(
                    "codigo", "CAFE",
                    "descricao", "Café da manhã no quarto × " + pessoas
                            + (pessoas == 1 ? " pessoa × " : " pessoas × ") + noites
                            + (noites == 1 ? " noite" : " noites"),
                    "precoUnitario", PRECO_ADICIONAL_CAFE,
                    "quantidade", (int) (pessoas * noites),
                    "valor", valor));
        }
        return lista;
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
    public String getPagamentoExternoId() { return pagamentoExternoId; }
    public void setPagamentoExternoId(String pagamentoExternoId) { this.pagamentoExternoId = pagamentoExternoId; }
    public String getPixQrCodeImagem() { return pixQrCodeImagem; }
    public void setPixQrCodeImagem(String pixQrCodeImagem) { this.pixQrCodeImagem = pixQrCodeImagem; }
    public String getPixDiferencaExternoId() { return pixDiferencaExternoId; }
    public void setPixDiferencaExternoId(String pixDiferencaExternoId) { this.pixDiferencaExternoId = pixDiferencaExternoId; }
    public String getPixDiferencaQrCodeImagem() { return pixDiferencaQrCodeImagem; }
    public void setPixDiferencaQrCodeImagem(String pixDiferencaQrCodeImagem) { this.pixDiferencaQrCodeImagem = pixDiferencaQrCodeImagem; }
    public String getPagamentoSaldoExternoId() { return pagamentoSaldoExternoId; }
    public void setPagamentoSaldoExternoId(String pagamentoSaldoExternoId) { this.pagamentoSaldoExternoId = pagamentoSaldoExternoId; }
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
    public BigDecimal getDescontoCupom() { return descontoCupom == null ? BigDecimal.ZERO : descontoCupom; }
    public void setDescontoCupom(BigDecimal descontoCupom) { this.descontoCupom = descontoCupom; }
    public String getCupomCodigo() { return cupomCodigo; }
    public void setCupomCodigo(String cupomCodigo) { this.cupomCodigo = cupomCodigo; }
    public boolean isCupomUsoContabilizado() { return cupomUsoContabilizado; }
    public void setCupomUsoContabilizado(boolean cupomUsoContabilizado) { this.cupomUsoContabilizado = cupomUsoContabilizado; }
    public List<PrecoNoite> getPrecosNoite() { return precosNoite; }
    public void setPrecosNoite(List<PrecoNoite> precosNoite) { this.precosNoite = precosNoite; }
    public long getPontosUsados() { return pontosUsados; }
    public void setPontosUsados(long pontosUsados) { this.pontosUsados = pontosUsados; }
    public BigDecimal getValorPago() { return valorPago; }
    public void setValorPago(BigDecimal valorPago) { this.valorPago = valorPago; }
    public BigDecimal getMultaCancelamento() { return multaCancelamento == null ? BigDecimal.ZERO : multaCancelamento; }
    public void setMultaCancelamento(BigDecimal multaCancelamento) { this.multaCancelamento = multaCancelamento; }
    public BigDecimal getReembolsoRegistrado() { return reembolsoRegistrado == null ? BigDecimal.ZERO : reembolsoRegistrado; }
    public void setReembolsoRegistrado(BigDecimal reembolsoRegistrado) { this.reembolsoRegistrado = reembolsoRegistrado; }
    public Instant getCanceladoEm() { return canceladoEm; }
    public void setCanceladoEm(Instant canceladoEm) { this.canceladoEm = canceladoEm; }
    public Instant getNoShowEm() { return noShowEm; }
    public void setNoShowEm(Instant noShowEm) { this.noShowEm = noShowEm; }
    public String getNoShowPor() { return noShowPor; }
    public void setNoShowPor(String noShowPor) { this.noShowPor = noShowPor; }
    public int getHospedes() { return hospedes == null ? 2 : hospedes; }
    public void setHospedes(int hospedes) { this.hospedes = hospedes; }
    public boolean isAdicionalSpa() { return Boolean.TRUE.equals(adicionalSpa); }
    public void setAdicionalSpa(boolean adicionalSpa) { this.adicionalSpa = adicionalSpa; }
    public boolean isAdicionalTransfer() { return Boolean.TRUE.equals(adicionalTransfer); }
    public void setAdicionalTransfer(boolean adicionalTransfer) { this.adicionalTransfer = adicionalTransfer; }
    public boolean isAdicionalCafe() { return Boolean.TRUE.equals(adicionalCafe); }
    public void setAdicionalCafe(boolean adicionalCafe) { this.adicionalCafe = adicionalCafe; }
    public BigDecimal getDiferencaPendente() { return diferencaPendente; }
    public void setDiferencaPendente(BigDecimal diferencaPendente) { this.diferencaPendente = diferencaPendente; }
    public BigDecimal getCreditoAlteracao() { return creditoAlteracao; }
    public void setCreditoAlteracao(BigDecimal creditoAlteracao) { this.creditoAlteracao = creditoAlteracao; }
    public String getPixDiferencaCopiaCola() { return pixDiferencaCopiaCola; }
    public void setPixDiferencaCopiaCola(String pixDiferencaCopiaCola) { this.pixDiferencaCopiaCola = pixDiferencaCopiaCola; }
    public Instant getPixDiferencaExpiraEm() { return pixDiferencaExpiraEm; }
    public void setPixDiferencaExpiraEm(Instant pixDiferencaExpiraEm) { this.pixDiferencaExpiraEm = pixDiferencaExpiraEm; }
    public boolean isCheckinFeito() { return checkinFeito; }
    public void setCheckinFeito(boolean checkinFeito) { this.checkinFeito = checkinFeito; }
    public boolean isCheckinRecepcaoFeito() { return checkinRecepcaoFeito; }
    public void setCheckinRecepcaoFeito(boolean checkinRecepcaoFeito) { this.checkinRecepcaoFeito = checkinRecepcaoFeito; }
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
