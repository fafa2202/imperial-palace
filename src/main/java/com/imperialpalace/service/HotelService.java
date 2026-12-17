package com.imperialpalace.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.imperialpalace.model.Alerta;
import com.imperialpalace.model.Auditoria;
import com.imperialpalace.model.CartaoSalvo;
import com.imperialpalace.model.ClubeImperial;
import com.imperialpalace.model.ConfigPreco;
import com.imperialpalace.model.Consumo;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Cupom;
import com.imperialpalace.model.Notificacao;
import com.imperialpalace.model.PainelDoc;
import com.imperialpalace.model.Plano;
import com.imperialpalace.model.PoliticaCancelamento;
import com.imperialpalace.model.PrecoNoite;
import com.imperialpalace.model.Quarto;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.model.Temporada;
import com.imperialpalace.payment.DemoPaymentProvider;
import com.imperialpalace.payment.PaymentProvider;
import com.imperialpalace.repository.AlertaRepository;
import com.imperialpalace.repository.AuditoriaRepository;
import com.imperialpalace.repository.CartaoSalvoRepository;
import com.imperialpalace.repository.ConfigPrecoRepository;
import com.imperialpalace.repository.ConsumoRepository;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.CupomRepository;
import com.imperialpalace.repository.NotificacaoRepository;
import com.imperialpalace.repository.PainelDocRepository;
import com.imperialpalace.repository.PoliticaCancelamentoRepository;
import com.imperialpalace.repository.QuartoRepository;
import com.imperialpalace.repository.ReservaRepository;
import com.imperialpalace.repository.TemporadaRepository;
import com.imperialpalace.web.AcessoNegadoException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Regras do hotel, implementadas no backend (não só no front).
 * Persistência de verdade: tudo fica no banco H2 em arquivo e sobrevive
 * a reiniciar o app (quartos, reservas, contas, pontos, cartões, painel).
 *
 * Regras dos quadros e do Sistema:
 * - trava de 15 min ao criar a reserva sem pagar;
 * - PIX expira em 30 min e cancela sozinho, liberando o quarto;
 * - conflito de quarto: quarto ocupado no período → sugere outro do
 *   mesmo padrão e andar (ex.: 402 ocupado → 405, mesma Vista Piscina);
 * - trava de calote: pagamento recusado/pendente bloqueia check-in e chave;
 * - chave digital liberada após pagamento + check-in online, só às 11h do dia da chegada;
 * - extrato ao vivo com preço por unidade e quantidade; gatilhos para camareira e mensageiro;
 * - Planos (Essencial 10%, Plus 20%, Premium 30% nas diárias) + taxa de serviço de 10%;
 * - Clube Imperial: 1 ponto por R$ 1, creditado no check-in online sobre o valor pago,
 *   consumo como complemento no check-out, estorno se cancelar depois do check-in.
 */
@Service
@Transactional
public class HotelService {

    private static final Logger LOG = LoggerFactory.getLogger(HotelService.class);

    /** Teto de noites por reserva e de antecedência (anti-abuso/DoS). */
    public static final int MAX_NOITES = 60;
    public static final int MAX_ANTECEDENCIA_DIAS = 365;

    /**
     * Trava global das operações que mexem em dinheiro/quarto (criar
     * reserva, pagar, cancelar, check-in/out...): serializa dentro da
     * instância para não haver double booking nem cobrança dupla em
     * cliques simultâneos. Complementa a trava otimista (@Version).
     */
    static final java.util.concurrent.locks.ReentrantLock TRAVA_GLOBAL =
            new java.util.concurrent.locks.ReentrantLock();

    public static final Duration TRAVA_MINUTOS = Duration.ofMinutes(15);
    public static final Duration PIX_MINUTOS = Duration.ofMinutes(30);
    /** Fuso do hotel — a chave só abre às 11h (horário de Brasília). */
    public static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    public static final LocalTime HORA_LIBERACAO_CHAVE = LocalTime.of(11, 0);
    /** Horário oficial de check-in: 14h (a janela gratuita de cancelamento
     *  de 48h conta até as 14h do dia da chegada — não até a meia-noite). */
    public static final LocalTime HORA_CHECKIN = LocalTime.of(14, 0);
    /** Horário oficial de check-out: 12h. */
    public static final LocalTime HORA_CHECKOUT = LocalTime.of(12, 0);
    /** Tolerância de 10 min no check-out (até 12h10 sem late check-out). */
    public static final Duration TOLERANCIA_CHECKOUT = Duration.ofMinutes(10);
    /** Estadia mínima: 1 diária (check-out sempre depois do check-in). */
    public static final int MIN_NOITES = 1;

    /** Frigobar e serviço de quarto — preço de 1 unidade. */
    public static final Map<String, BigDecimal> FRIGOBAR = Map.ofEntries(
            Map.entry("Água — frigobar", new BigDecimal("8.00")),
            Map.entry("Refrigerante — frigobar", new BigDecimal("12.00")),
            Map.entry("Cerveja — frigobar", new BigDecimal("18.00")),
            Map.entry("Vinho — frigobar", new BigDecimal("95.00")),
            Map.entry("Suco — frigobar", new BigDecimal("14.00")),
            Map.entry("Snacks — frigobar", new BigDecimal("16.00")),
            Map.entry("Chocolate — frigobar", new BigDecimal("15.00")),
            Map.entry("Frutas — frigobar", new BigDecimal("24.00")),
            Map.entry("Café da manhã no quarto", new BigDecimal("45.00")),
            Map.entry("Spa — massagem 50 min", new BigDecimal("150.00")));

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Clock clock;
    private final PaymentProvider pagamento;
    private final QuartoRepository quartosRepo;
    private final ReservaRepository reservasRepo;
    private final ConsumoRepository consumosRepo;
    private final AlertaRepository alertasRepo;
    private final NotificacaoRepository notificacoesRepo;
    private final ContaRepository contasRepo;
    private final CartaoSalvoRepository cartoesRepo;
    private final PainelDocRepository paineisRepo;
    private final AuditoriaRepository auditoriasRepo;
    private final PoliticaCancelamentoRepository politicaRepo;
    private final ConfigPrecoRepository configPrecoRepo;
    private final TemporadaRepository temporadasRepo;
    private final CupomRepository cuponsRepo;

    /** Leitura de notificação geral por conta (setter p/ manter o construtor). */
    private com.imperialpalace.repository.NotificacaoLeituraRepository notificacaoLeiturasRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNotificacaoLeiturasRepo(
            com.imperialpalace.repository.NotificacaoLeituraRepository repo) {
        this.notificacaoLeiturasRepo = repo;
    }

    public HotelService(Clock clock, PaymentProvider pagamento,
                        QuartoRepository quartosRepo, ReservaRepository reservasRepo,
                        ConsumoRepository consumosRepo, AlertaRepository alertasRepo,
                        NotificacaoRepository notificacoesRepo, ContaRepository contasRepo,
                        CartaoSalvoRepository cartoesRepo, PainelDocRepository paineisRepo,
                        AuditoriaRepository auditoriasRepo,
                        PoliticaCancelamentoRepository politicaRepo,
                        ConfigPrecoRepository configPrecoRepo,
                        TemporadaRepository temporadasRepo,
                        CupomRepository cuponsRepo) {
        this.clock = clock;
        this.pagamento = pagamento;
        this.quartosRepo = quartosRepo;
        this.reservasRepo = reservasRepo;
        this.consumosRepo = consumosRepo;
        this.alertasRepo = alertasRepo;
        this.notificacoesRepo = notificacoesRepo;
        this.contasRepo = contasRepo;
        this.cartoesRepo = cartoesRepo;
        this.paineisRepo = paineisRepo;
        this.auditoriasRepo = auditoriasRepo;
        this.politicaRepo = politicaRepo;
        this.configPrecoRepo = configPrecoRepo;
        this.temporadasRepo = temporadasRepo;
        this.cuponsRepo = cuponsRepo;
        // O seed/migração roda no @PostConstruct (inicializar), dentro de
        // uma transação de verdade: atualizar linha antiga (ex.: mapear o
        // tipo do 402 num banco existente) fora de transação vira INSERT
        // duplicado quando a linha tem @Version nula e derruba a subida.
    }

    private org.springframework.transaction.PlatformTransactionManager txManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTxManager(org.springframework.transaction.PlatformTransactionManager txManager) {
        this.txManager = txManager;
    }

    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @jakarta.annotation.PostConstruct
    void inicializar() {
        if (txManager != null) {
            new org.springframework.transaction.support.TransactionTemplate(txManager)
                    .executeWithoutResult(status -> {
                        // Banco antigo: version NULL quebra o update pelo
                        // Hibernate — normaliza antes de migrar qualquer linha.
                        com.imperialpalace.web.ReparoBanco.normalizarVersoes(jdbc);
                        semear();
                    });
        } else {
            semear();
        }
    }

    /**
     * Adquire a trava global e só solta depois do commit/rollback da
     * transação (senão outra thread entra, não vê a gravação ainda não
     * commitada e duplica reserva/cobrança). Uso: travar(); try { ... }
     * finally { destravar(); }
     */
    static void travar() {
        TRAVA_GLOBAL.lock();
    }

    static void destravar() {
        if (TRAVA_GLOBAL.getHoldCount() > 1) {
            TRAVA_GLOBAL.unlock();
            return;
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .registerSynchronization(
                            new org.springframework.transaction.support.TransactionSynchronization() {
                                @Override
                                public void afterCompletion(int status) {
                                    if (TRAVA_GLOBAL.isHeldByCurrentThread()) {
                                        TRAVA_GLOBAL.unlock();
                                    }
                                }
                            });
        } else {
            TRAVA_GLOBAL.unlock();
        }
    }

    /** Valida período de estadia: mínimo de 1 diária, futuro (ou hoje),
     *  teto de noites e antecedência. */
    private void validarPeriodo(LocalDate checkin, LocalDate checkout, boolean exigirFuturo) {
        if (checkin == null || checkout == null
                || ChronoUnit.DAYS.between(checkin, checkout) < MIN_NOITES) {
            throw new IllegalArgumentException(
                    "A estadia mínima é de 1 diária — o check-out precisa ser depois do check-in.");
        }
        long noites = ChronoUnit.DAYS.between(checkin, checkout);
        if (noites > MAX_NOITES) {
            throw new IllegalArgumentException("A reserva é de no máximo " + MAX_NOITES
                    + " noites. Para estadias maiores, fale com a Recepção.");
        }
        if (exigirFuturo && checkin.isBefore(hoje())) {
            throw new IllegalArgumentException("A data de check-in não pode ser no passado.");
        }
        if (checkin.isAfter(hoje().plusDays(MAX_ANTECEDENCIA_DIAS))) {
            throw new IllegalArgumentException("Reservas com no máximo "
                    + MAX_ANTECEDENCIA_DIAS + " dias de antecedência.");
        }
    }

    private Instant agora() { return Instant.now(clock); }
    private LocalDate hoje() { return LocalDate.now(clock.withZone(ZONA)); }
    private ZonedDateTime agoraLocal() { return ZonedDateTime.now(clock.withZone(ZONA)); }

    // ---- dados iniciais (só na primeira vez — depois ficam no banco) ----

    private void semear() {
        garantirInventario();
        // Painel administrativo de liderança nova (ex.: Administrador) em
        // banco antigo: cria só o que falta, sem tocar nos existentes.
        for (String cargo : com.imperialpalace.auth.AuthService.LIDERANCAS) {
            if (!paineisRepo.existsById(cargo)) {
                paineisRepo.save(new PainelDoc(cargo, painelPadraoJson(cargo), agora()));
            }
        }
        // Sem reservas semeadas: o banco nasce com ZERO reservas e a
        // ocupação é 100% baseada em reservas reais criadas no app
        // (antes havia 7 reservas semeadas — 401 e 407 ocupados, 402 com
        // a fixa de 15/11 a 18/11/2026 — removidas em 02/12/2026, §22).
        if (notificacoesRepo.count() == 0) {
            semearNotificacoesGerais();
        }
        if (paineisRepo.count() == 0) {
            semearPaineisAdmin();
        }
        // Precificação dinâmica (lote 2, história 3): fim de semana ativo
        // a 1,2× por padrão; o cupom BEMVINDO10 já nasce ativo (10% off,
        // válido 30 dias, mínimo R$ 500, limite 100 usos).
        if (configPrecoRepo.count() == 0) {
            configPrecoRepo.save(new ConfigPreco());
        }
        if (cuponsRepo.count() == 0) {
            Cupom bemvindo = new Cupom();
            bemvindo.setCodigo("BEMVINDO10");
            bemvindo.setTipo("PERCENTUAL");
            bemvindo.setValor(new BigDecimal("10"));
            bemvindo.setValidadeInicio(hoje());
            bemvindo.setValidadeFim(hoje().plusDays(30));
            bemvindo.setLimiteUsos(100);
            bemvindo.setValorMinimo(new BigDecimal("500"));
            bemvindo.setAtivo(true);
            cuponsRepo.save(bemvindo);
        } else {
            // BEMVINDO10 ativo mas vencido (seed de 30 dias): renova a
            // validade para o cupom de boas-vindas não morrer para sempre.
            // Se o Gerente Geral desativou, respeita e não renova.
            cuponsRepo.findByCodigoIgnoreCase("BEMVINDO10").ifPresent(c -> {
                if (c.isAtivo() && c.getValidadeFim() != null && hoje().isAfter(c.getValidadeFim())) {
                    c.setValidadeInicio(hoje());
                    c.setValidadeFim(hoje().plusDays(30));
                    if (c.getLimiteUsos() != null && c.getUsos() >= c.getLimiteUsos()) {
                        c.setLimiteUsos(c.getUsos() + 100);
                    }
                    cuponsRepo.save(c);
                }
            });
        }
    }

    /**
     * Inventário oficial do hotel: 79 quartos em 8 andares, 77 vendáveis
     * e 2 de apoio fora da venda (101/102). Categorias e diárias:
     * Standard R$ 350 · Deluxe R$ 500 · Suíte Executiva R$ 780 ·
     * Família R$ 950 · Suíte Master R$ 1.250.
     *
     * Distribuição (andar = numero/100):
     *   1º (101–111): 101/102 apoio (não vendáveis) + 103–111 Standard
     *   2º (201–211): 201–206 Standard + 207–211 Deluxe
     *   3º/4º/5º (x01–x08): quartos históricos, mesmo número/diária/
     *     capacidade de antes — x01/x06 Deluxe, x02/x05/x08 Suíte
     *     Executiva (antes "Vista Piscina"), x03 Família, x04/x07 Suíte
     *     Master (antes "Imperial"). 402/405/508 continuam existindo e
     *     reserváveis pelo mesmo preço (402/405 R$ 780, 508 R$ 780).
     *   6º (601–612): 601–604 Deluxe + 605–608 Executiva + 609–612 Família
     *   7º (701–712): 701–704 Executiva + 705–708 Família + 709–712 Master
     *   8º (801–809): 801–802 Executiva + 803–804 Família + 805–809 Master
     * Totais vendáveis: Standard 15, Deluxe 15, Executiva 19, Família 13,
     * Master 15 = 77 (+2 apoio = 79).
     */
    private record SpecQuarto(int numero, String tipo, String nome, String descricao,
                              String vista, int capacidade, int metragemM2,
                              String diaria, String foto, boolean vendavel) {}

    private static SpecQuarto spec(int numero, String categoria) {
        return switch (categoria) {
            case "Standard" -> new SpecQuarto(numero, "Standard", "Quarto Standard",
                    "Quarto aconchegante com cama queen, ar-condicionado e café da manhã incluso.",
                    "Cidade", 2, 24, "350.00", "media/room-deluxe.jpg", true);
            case "Deluxe" -> new SpecQuarto(numero, "Deluxe", "Quarto Deluxe",
                    "Varanda com vista para o jardim, banheira de imersão e café da manhã incluso.",
                    "Jardim", 2, 32, "500.00", "media/room-deluxe.jpg", true);
            case "Suíte Executiva" -> new SpecQuarto(numero, "Suíte Executiva", "Suíte Executiva",
                    "Varanda de frente para a piscina, sol da tarde e vista para o jardim.",
                    "Piscina", 3, 45, "780.00", "media/room-villa.jpg", true);
            case "Família" -> new SpecQuarto(numero, "Família", "Suíte Família",
                    "Dois ambientes, varanda ampla e espaço de sobra para toda a família.",
                    "Jardim", 5, 56, "950.00", "media/room-family.jpg", true);
            case "Suíte Master" -> new SpecQuarto(numero, "Suíte Master", "Suíte Master",
                    "Sala de estar, piscina privativa e o pôr do sol mais disputado do hotel.",
                    "Piscina e mar", 4, 68, "1250.00", "media/room-suite.jpg", true);
            default -> throw new IllegalArgumentException("Categoria desconhecida: " + categoria);
        };
    }

    private static List<SpecQuarto> catalogoQuartos() {
        List<SpecQuarto> catalogo = new ArrayList<>();
        // 1º andar: 101/102 de apoio (fora da venda) + Standard.
        catalogo.add(new SpecQuarto(101, "Apoio", "Quarto de apoio — Governança",
                "Quarto de apoio da Governança (rouparia e material de limpeza). Fora da venda.",
                "Interna", 0, 18, "350.00", "media/room-deluxe.jpg", false));
        catalogo.add(new SpecQuarto(102, "Apoio", "Quarto de apoio — Manutenção",
                "Quarto de apoio da Manutenção (ferramentas e peças). Fora da venda.",
                "Interna", 0, 18, "350.00", "media/room-deluxe.jpg", false));
        for (int n = 103; n <= 111; n++) catalogo.add(spec(n, "Standard"));
        // 2º andar.
        for (int n = 201; n <= 206; n++) catalogo.add(spec(n, "Standard"));
        for (int n = 207; n <= 211; n++) catalogo.add(spec(n, "Deluxe"));
        // 3º, 4º e 5º andares históricos (x01–x08), mesma diária de antes.
        String[] historico = {"Deluxe", "Suíte Executiva", "Família", "Suíte Master",
                "Suíte Executiva", "Deluxe", "Suíte Master", "Suíte Executiva"};
        for (int andar : new int[]{3, 4, 5}) {
            for (int i = 0; i < 8; i++) {
                catalogo.add(spec(andar * 100 + i + 1, historico[i]));
            }
        }
        // 6º andar.
        for (int n = 601; n <= 604; n++) catalogo.add(spec(n, "Deluxe"));
        for (int n = 605; n <= 608; n++) catalogo.add(spec(n, "Suíte Executiva"));
        for (int n = 609; n <= 612; n++) catalogo.add(spec(n, "Família"));
        // 7º andar.
        for (int n = 701; n <= 704; n++) catalogo.add(spec(n, "Suíte Executiva"));
        for (int n = 705; n <= 708; n++) catalogo.add(spec(n, "Família"));
        for (int n = 709; n <= 712; n++) catalogo.add(spec(n, "Suíte Master"));
        // 8º andar (cobertura).
        for (int n = 801; n <= 802; n++) catalogo.add(spec(n, "Suíte Executiva"));
        for (int n = 803; n <= 804; n++) catalogo.add(spec(n, "Família"));
        for (int n = 805; n <= 809; n++) catalogo.add(spec(n, "Suíte Master"));
        return catalogo;
    }

    /** Categoria nova equivalente ao tipo antigo (migração de banco existente). */
    private static String categoriaEquivalente(String tipoAntigo) {
        if (tipoAntigo == null) return null;
        return switch (tipoAntigo.trim()) {
            case "Quarto Deluxe" -> "Deluxe";
            case "Suíte Vista Piscina" -> "Suíte Executiva";
            case "Suíte Família" -> "Família";
            case "Suíte Imperial" -> "Suíte Master";
            default -> null;
        };
    }

    /**
     * Migração/seed IDEMPOTENTE do inventário (roda a cada subida):
     * banco novo nasce com os 79 quartos; banco existente ganha só os
     * quartos que faltam, sem apagar reservas nem dados. Quarto que já
     * existe mantém número, diária, capacidade, foto, desconto, limpeza
     * e manutenção — só o tipo/nome antigos são mapeados para a nova
     * categoria equivalente (preço já apresentado não muda: 402 segue
     * R$ 780). Tipo editado manualmente para outro valor é respeitado.
     * Rodar de novo não duplica nem altera nada.
     * (package-private para o teste de migração de banco antigo)
     */
    void garantirInventario() {
        for (SpecQuarto s : catalogoQuartos()) {
            Optional<Quarto> existente = quartosRepo.findById(s.numero());
            if (existente.isEmpty()) {
                Quarto q = new Quarto(s.numero(), s.tipo(), s.nome(), s.descricao(),
                        s.vista(), s.capacidade(), s.metragemM2(),
                        new BigDecimal(s.diaria()), s.foto());
                q.setVendavel(s.vendavel());
                if (!s.vendavel()) {
                    q.setEmManutencao(true);
                    q.setManutencaoMotivo("Quarto de apoio fora da venda (não vendável).");
                    q.setManutencaoDesde(agora());
                    q.setManutencaoPor("Sistema (inventário oficial)");
                    q.setManutencaoAte(null);
                }
                quartosRepo.save(q);
            } else {
                Quarto q = existente.get();
                String categoria = categoriaEquivalente(q.getTipo());
                boolean mexeu = false;
                if (categoria != null) {
                    q.setTipo(categoria);
                    // Nome só acompanha se ainda era o nome padrão antigo.
                    if (q.getNome() == null || categoriaEquivalente(q.getNome()) != null
                            || "Quarto Deluxe".equals(q.getNome())) {
                        q.setNome(spec(q.getNumero(), categoria).nome());
                    }
                    mexeu = true;
                }
                if (q.getVendavel() == null) {
                    q.setVendavel(s.vendavel());
                    mexeu = true;
                }
                if (mexeu) quartosRepo.save(q);
            }
        }
    }

    private void semearNotificacoesGerais() {
        notificar("GERAL", "Bem-vindo ao Imperial Palace",
                "Ganhe 10% de desconto na sua primeira reserva com o plano Essencial.", "desconto");
        notificar("GERAL", "Spa em oferta",
                "Massagens com 20% de desconto esta semana. Agende na recepção do spa.", "novidade");
        notificar("GERAL", "Nova Suíte Imperial",
                "Conheça a nossa suíte presidencial com vista para o mar.", "novidade");
        notificar("GERAL", "Evento no hotel",
                "Jantar especial neste fim de semana no restaurante do hotel.", "novidade");
        // 5 notificações, 4 não lidas — o sino do snapshot da auditoria
        // marcava 4 (SISTEMA-SPEC.md §4.4 / §23.1).
        Notificacao ofertaSemana = new Notificacao("GERAL", "Oferta da semana",
                "Reserve 2 diárias e ganhe 50% na segunda diária.", "desconto", agora());
        ofertaSemana.setLida(true);
        notificacoesRepo.save(ofertaSemana);
    }

    private void semearPaineisAdmin() {
        for (String cargo : com.imperialpalace.auth.AuthService.LIDERANCAS) {
            paineisRepo.save(new PainelDoc(cargo, painelPadraoJson(cargo), agora()));
        }
    }

    /** Conteúdo padrão do painel administrativo (6 abas) de um cargo de liderança. */
    public static String painelPadraoJson(String cargo) {
        Map<String, Object> doc = new LinkedHashMap<>();
        Map<String, Object> ind = new LinkedHashMap<>();
        ind.put("Ocupação", "80%");
        ind.put("Diária média", "R$ 500");
        ind.put("RevPAR", "R$ 400");
        ind.put("Funcionários", "50");
        ind.put("Receita", "R$ 326.400,00");
        ind.put("Despesas", "R$ 238.100,00");
        ind.put("Lucro", "R$ 88.300,00");
        doc.put("indicadores", ind);
        doc.put("receita", 326400);
        doc.put("despesas", 238100);
        doc.put("lucro", 88300);
        doc.put("tarefas", List.of(
                Map.of("titulo", "Revisar reservas de hoje", "detalhe", "Chegadas e saídas do dia", "status", "Pendente"),
                Map.of("titulo", "Fechar o caixa", "detalhe", "Conferir débitos e recebimentos", "status", "Pendente")));
        doc.put("equipe", List.of(
                Map.of("nome", "Equipe de recepção", "cargo", "Recepção", "status", "Ativa"),
                Map.of("nome", "Equipe de governança", "cargo", "Governança", "status", "Ativa")));
        doc.put("alertas", List.of("Revisar o movimento de hoje no painel de reservas."));
        doc.put("financeiroMensal", List.of(
                Map.of("mes", "Jun/2026", "receita", 301200, "lucro", 81200),
                Map.of("mes", "Jul/2026", "receita", 315800, "lucro", 84500),
                Map.of("mes", "Ago/2026", "receita", 326400, "lucro", 88300)));
        doc.put("cargo", cargo);
        doc.put("demonstrativo", true);
        doc.put("aviso", "Números de exemplo (demonstração) — edite no painel ou veja os KPIs reais.");
        try {
            return JSON.writeValueAsString(doc);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    // ---- quartos --------------------------------------------------------

    public List<Quarto> listarQuartos() {
        return quartosRepo.findAll().stream()
                .sorted(Comparator.comparingInt(Quarto::numero)).toList();
    }

    public Optional<Quarto> quarto(int numero) {
        return quartosRepo.findById(numero);
    }

    /** Mapa do andar: cada quarto com se está ocupado hoje e até quando.
     *  Expira as travas antes de ler: uma trava de 15 min ou um PIX de
     *  30 min vencido não pode continuar bloqueando o quarto no mapa
     *  (as outras leituras — ocupação, próxima-livre, disponibilidade —
     *  já expiravam; o mapa era o único caminho que não expirava). */
    /** Status que bloqueiam o quarto para nova reserva no período. */
    static final List<Reserva.Status> STATUS_BLOQUEANTES = List.of(
            Reserva.Status.TRAVADA, Reserva.Status.AGUARDANDO_PIX,
            Reserva.Status.PAGA, Reserva.Status.CHECKIN_BLOQUEADO);

    public List<Map<String, Object>> mapaQuartos() {
        verificarExpiracoes();
        LocalDate dia = hoje();
        List<Reserva> ativas = reservasRepo.findByStatusInAndCheckoutAfter(STATUS_BLOQUEANTES, dia);
        return listarQuartos().stream().map(q -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("numero", q.getNumero());
            linha.put("tipo", q.getTipo());
            linha.put("nome", q.getNome());
            linha.put("descricao", q.getDescricao());
            linha.put("vista", q.getVista());
            linha.put("capacidade", q.getCapacidade());
            linha.put("metragemM2", q.getMetragemM2());
            linha.put("diaria", q.diariaEfetiva());
            linha.put("diariaBase", q.getDiaria());
            linha.put("descontoPercentual", q.getDescontoPercentual());
            linha.put("foto", q.getFoto());
            linha.put("vendavel", q.isVendavel());
            linha.put("emLimpeza", q.isEmLimpeza());
            linha.put("limpezaDesde", q.getLimpezaDesde() == null ? "" : q.getLimpezaDesde().toString());
            linha.put("emManutencao", q.isEmManutencao());
            linha.put("manutencaoAte", q.getManutencaoAte() == null ? "" : q.getManutencaoAte().toString());
            // "Ocupado" é só estadia PAGA cobrindo hoje. Trava de 15 min /
            // PIX aguardando / check-in bloqueado NÃO é ocupação: é
            // bloqueio temporário ("bloqueado"), sem inflar a ocupação.
            Optional<Reserva> ocupacao = ativas.stream()
                    .filter(r -> r.getQuartoNumero() == q.getNumero()
                            && r.getStatus() == Reserva.Status.PAGA
                            && !dia.isBefore(r.getCheckin()) && dia.isBefore(r.getCheckout()))
                    .findFirst();
            boolean bloqueado = ativas.stream()
                    .anyMatch(r -> r.getQuartoNumero() == q.getNumero()
                            && r.getStatus() != Reserva.Status.PAGA
                            && !dia.isBefore(r.getCheckin()) && dia.isBefore(r.getCheckout()));
            linha.put("ocupado", ocupacao.isPresent());
            linha.put("bloqueado", bloqueado);
            linha.put("disponivel", q.isVendavel() && !ocupacao.isPresent() && !bloqueado
                    && !q.isEmManutencao() && !q.isEmLimpeza());
            linha.put("ocupadoAte", ocupacao.map(r -> r.getCheckout().toString()).orElse(""));
            linha.put("avisoOcupado", ocupacao.isPresent() ? "Quarto ocupado no momento"
                    : bloqueado ? "Quarto temporariamente reservado" : "");
            Optional<Reserva> futura = ativas.stream()
                    .filter(r -> r.getQuartoNumero() == q.getNumero()
                            && r.getCheckin().isAfter(dia))
                    .min(Comparator.comparing(Reserva::getCheckin));
            linha.put("reservaChega", futura.map(r -> r.getCheckin().toString()).orElse(""));
            linha.put("reservaAte", futura.map(r -> r.getCheckout().toString()).orElse(""));
            return linha;
        }).toList();
    }

    /** Ocupado hoje de verdade (estadia paga cobrindo hoje). */
    public boolean quartoOcupadoHoje(int numero) {
        verificarExpiracoes();
        LocalDate dia = hoje();
        return reservasRepo.contarConflitos(numero, List.of(Reserva.Status.PAGA), null,
                dia, dia.plusDays(1)) > 0;
    }

    // ---- gestão de quartos (só o Gerente Geral cria quartos e muda diárias) ----

    /** Valida os dados de um quarto (criação/edição) — sem diária/capacidade negativa. */
    private void validarDadosQuarto(Quarto q, boolean criacao) {
        if (q == null) throw new IllegalArgumentException("Informe os dados do quarto.");
        if (criacao && (q.getNumero() < 100 || q.getNumero() > 999)) {
            throw new IllegalArgumentException("O número do quarto vai de 100 a 999.");
        }
        if (q.getDiaria() != null && (q.getDiaria().signum() <= 0
                || q.getDiaria().compareTo(new BigDecimal("100000")) > 0)) {
            throw new IllegalArgumentException("A diária precisa ser maior que zero (até R$ 100.000).");
        }
        if (criacao && q.getDiaria() == null) {
            throw new IllegalArgumentException("Informe a diária do quarto.");
        }
        if (q.getCapacidade() < 0 || q.getCapacidade() > 20
                || (criacao && q.getCapacidade() < 1)) {
            throw new IllegalArgumentException("A capacidade vai de 1 a 20 hóspedes.");
        }
        if (q.getMetragemM2() < 0 || q.getMetragemM2() > 1000
                || (criacao && q.getMetragemM2() < 1)) {
            throw new IllegalArgumentException("A metragem vai de 1 a 1.000 m².");
        }
        if ((q.getTipo() != null && q.getTipo().length() > 80)
                || (q.getNome() != null && q.getNome().length() > 120)
                || (q.getDescricao() != null && q.getDescricao().length() > 500)
                || (q.getVista() != null && q.getVista().length() > 80)
                || (q.getFoto() != null && q.getFoto().length() > 500)) {
            throw new IllegalArgumentException("Algum campo do quarto está longo demais.");
        }
    }

    public Quarto criarQuarto(String cargo, Quarto dados) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só o Gerente Geral pode cadastrar um quarto novo.");
            }
            validarDadosQuarto(dados, true);
            if (quartosRepo.existsById(dados.getNumero())) {
                throw new IllegalStateException("O quarto " + dados.getNumero() + " já existe.");
            }
            // Só os campos do cadastro entram (nada de mass assignment:
            // emManutencao/emLimpeza/desconto do corpo são ignorados).
            Quarto quarto = new Quarto(dados.getNumero(),
                    dados.getTipo() == null ? "" : dados.getTipo().trim(),
                    dados.getNome() == null ? "" : dados.getNome().trim(),
                    dados.getDescricao() == null ? "" : dados.getDescricao().trim(),
                    dados.getVista() == null ? "" : dados.getVista().trim(),
                    dados.getCapacidade(), dados.getMetragemM2(),
                    dados.getDiaria().setScale(2, RoundingMode.HALF_UP),
                    dados.getFoto() == null ? "" : dados.getFoto().trim());
            Quarto salvo = quartosRepo.saveAndFlush(quarto);
            registrarAuditoria(null, cargo, "QUARTO_CRIADO", "quarto:" + salvo.getNumero(),
                    "", "Diária " + brl(salvo.getDiaria()), "Quarto cadastrado pelo Gerente Geral.");
            return salvo;
    
        } finally {
            destravar();
        }
    }

    public Quarto atualizarQuarto(String cargo, int numero, Quarto dados) {
        travar();
        try {
            return atualizarQuarto(cargo, null, numero, dados);
    
        } finally {
            destravar();
        }
    }

    /**
     * Editar um quarto: os 4 cargos de gestão (Proprietário, Gerente Geral,
     * Gerente de Operações e Gerente de Recepção) podem mudar tipo, nome,
     * descrição, vista, capacidade, metragem e foto — mas a DIÁRIA só o
     * Gerente Geral muda. Quem não é Gerente Geral e tenta mudar a diária
     * toma 403 com mensagem clara (o resto da edição continua valendo).
     * Mudança de diária gera registro de auditoria (história 3).
     */
    public Quarto atualizarQuarto(String cargo, String usuario, int numero, Quarto dados) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeGerenciarQuartos(cargo)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só Proprietário, Administrador, Gerente Geral, Gerente de Operações e Gerente de Recepção podem editar quartos.");
            }
            validarDadosQuarto(dados, false);
            Quarto q = quartosRepo.findById(numero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + numero + " não existe."));
            if (dados.getDiaria() != null && q.getDiaria() != null
                    && dados.getDiaria().compareTo(q.getDiaria()) != 0
                    && !com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só o Gerente Geral pode alterar a diária do quarto " + numero + ".");
            }
            // Atualização PARCIAL: só muda o campo que veio na requisição.
            // Antes, mandar só a diária (ex.: {diaria: 600}) apagava tipo,
            // nome, descrição, vista, capacidade, metragem e foto do quarto
            // (ficavam null/0) — foi o que zerou o 402 ao vivo.
            BigDecimal diariaAntiga = q.getDiaria();
            if (dados.getTipo() != null) q.setTipo(dados.getTipo());
            if (dados.getNome() != null) q.setNome(dados.getNome());
            if (dados.getDescricao() != null) q.setDescricao(dados.getDescricao());
            if (dados.getVista() != null) q.setVista(dados.getVista());
            if (dados.getCapacidade() > 0) q.setCapacidade(dados.getCapacidade());
            if (dados.getMetragemM2() > 0) q.setMetragemM2(dados.getMetragemM2());
            if (com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)
                    && dados.getDiaria() != null) {
                q.setDiaria(dados.getDiaria());
            }
            if (dados.getFoto() != null) q.setFoto(dados.getFoto());
            Quarto salvo = quartosRepo.save(q);
            // Auditoria (história 3): mudança de tarifa registra quem, quando e os valores.
            if (diariaAntiga != null && salvo.getDiaria() != null
                    && diariaAntiga.compareTo(salvo.getDiaria()) != 0) {
                registrarAuditoria(usuario, cargo, "MUDANCA_TARIFA", "quarto:" + numero,
                        brl(diariaAntiga), brl(salvo.getDiaria()),
                        "Diária do quarto " + numero + " alterada.");
            }
            return salvo;
    
        } finally {
            destravar();
        }
    }

    public Quarto aplicarDesconto(String cargo, int numero, int descontoPercentual) {
        travar();
        try {
            return aplicarDesconto(cargo, null, numero, descontoPercentual);
    
        } finally {
            destravar();
        }
    }

    /**
     * Desconto manual na diária (sem cupom): o Gerente Geral pode aplicar
     * de 0 a 30%; os outros cargos de liderança, no máximo 15% — acima
     * disso é 403. O preço com desconto reflete na hora no mapa e na
     * reserva (a diária guardada na reserva é a que valia na criação).
     * Gera registro de auditoria (história 3).
     */
    public Quarto aplicarDesconto(String cargo, String usuario, int numero, int descontoPercentual) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.ehLideranca(cargo)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só os cargos de liderança podem aplicar desconto na diária.");
            }
            if (descontoPercentual < 0 || descontoPercentual > 30) {
                throw new IllegalArgumentException("O desconto na diária vai de 0% a 30%.");
            }
            if (descontoPercentual > 15 && !com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Desconto acima de 15% só o Gerente Geral pode aplicar.");
            }
            Quarto q = quartosRepo.findById(numero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + numero + " não existe."));
            int descontoAntigo = q.getDescontoPercentual();
            q.setDescontoPercentual(descontoPercentual);
            Quarto salvo = quartosRepo.save(q);
            if (descontoAntigo != descontoPercentual) {
                registrarAuditoria(usuario, cargo, "DESCONTO", "quarto:" + numero,
                        descontoAntigo + "%", descontoPercentual + "%",
                        "Desconto manual na diária do quarto " + numero + ".");
            }
            return salvo;
    
        } finally {
            destravar();
        }
    }

    public void removerQuarto(String cargo, String usuario, int numero) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeGerenciarQuartos(cargo)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só Proprietário, Administrador, Gerente Geral, Gerente de Operações e Gerente de Recepção podem remover quartos.");
            }
            if (!quartosRepo.existsById(numero)) {
                throw new IllegalArgumentException("Quarto " + numero + " não existe.");
            }
            verificarExpiracoes();
            if (reservasRepo.existsByQuartoNumeroAndStatusInAndCheckoutGreaterThanEqual(
                    numero, STATUS_BLOQUEANTES, hoje())) {
                throw new IllegalStateException("O quarto " + numero
                        + " tem reserva ativa ou futura — não pode ser removido agora.");
            }
            quartosRepo.deleteById(numero);
            registrarAuditoria(usuario, cargo, "QUARTO_REMOVIDO", "quarto:" + numero,
                    "Existente", "Removido", "Quarto removido do cadastro.");
    
        } finally {
            destravar();
        }
    }

    public void removerQuarto(String cargo, int numero) {
        travar();
        try {
            removerQuarto(cargo, null, numero);
    
        } finally {
            destravar();
        }
    }

    // ---- reservas -------------------------------------------------------

    /** Reserva simples (demonstração, sem login): sem plano, sem pontos. */
    public Reserva criarReserva(int quartoNumero, String hospedeNome,
                                LocalDate checkin, LocalDate checkout) {
        travar();
        try {
            return criarReserva(quartoNumero, hospedeNome, checkin, checkout, null, null, 0);
    
        } finally {
            destravar();
        }
    }

    /**
     * Reserva com conta, plano e pontos. O desconto do plano é calculado nas
     * diárias; 1.000 pontos do Clube Imperial valem R$ 50 de desconto
     * (combinável com o plano). Os pontos só são debitados no pagamento.
     */
    public Reserva criarReserva(int quartoNumero, String hospedeNome,
                                LocalDate checkin, LocalDate checkout,
                                String contaEmail, String planoNome, long pontosUsados) {
        travar();
        try {
            return criarReserva(quartoNumero, hospedeNome, checkin, checkout,
                    contaEmail, planoNome, pontosUsados, 2, false, false, false);
    
        } finally {
            destravar();
        }
    }

    /**
     * Reserva com conta, plano, pontos, hóspedes e adicionais (história 2).
     * Os preços dos adicionais são calculados NO SERVIDOR (Reserva) — o
     * cliente só diz quais itens quer, nunca o valor. Hóspedes: padrão 2,
     * máximo = capacidade do quarto.
     */
    public Reserva criarReserva(int quartoNumero, String hospedeNome,
                                LocalDate checkin, LocalDate checkout,
                                String contaEmail, String planoNome, long pontosUsados,
                                int hospedes, boolean adicionalSpa,
                                boolean adicionalTransfer, boolean adicionalCafe) {
        travar();
        try {
            return criarReserva(quartoNumero, hospedeNome, checkin, checkout,
                    contaEmail, planoNome, pontosUsados, hospedes, adicionalSpa,
                    adicionalTransfer, adicionalCafe, null);
    
        } finally {
            destravar();
        }
    }

    /**
     * Reserva com cupom promocional (lote 2, história 3). O cupom é
     * validado na criação (validade, limite de usos, valor mínimo) e o
     * desconto incide sobre o subtotal das diárias APÓS o desconto do
     * plano; o uso só é contabilizado no pagamento.
     */
    public Reserva criarReserva(int quartoNumero, String hospedeNome,
                                LocalDate checkin, LocalDate checkout,
                                String contaEmail, String planoNome, long pontosUsados,
                                int hospedes, boolean adicionalSpa,
                                boolean adicionalTransfer, boolean adicionalCafe,
                                String cupomCodigo) {
        travar();
        try {
            Quarto quarto = quarto(quartoNumero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoNumero + " não existe."));
            if (!quarto.isVendavel()) {
                throw new IllegalStateException("O quarto " + quartoNumero
                        + " é de apoio da equipe e não está disponível para reserva.");
            }
            if (hospedeNome == null || hospedeNome.isBlank() || hospedeNome.trim().length() > 120) {
                throw new IllegalArgumentException("Informe o nome do hóspede (até 120 caracteres).");
            }
            validarPeriodo(checkin, checkout, true);
            if (hospedes < 1) {
                throw new IllegalArgumentException("Informe pelo menos 1 hóspede.");
            }
            int qtdHospedes = hospedes;
            if (qtdHospedes > quarto.getCapacidade()) {
                throw new IllegalArgumentException("O quarto " + quartoNumero + " é para até "
                        + quarto.getCapacidade() + " hóspedes.");
            }
            if (pontosUsados < 0) {
                throw new IllegalArgumentException("Os pontos usados não podem ser negativos.");
            }
            Conta conta = contaEmail == null ? null : contasRepo.findById(contaEmail.trim().toLowerCase()).orElse(null);
            // O desconto é SÓ do plano ATUAL da conta (ativado em Planos). O plano
            // que o cliente manda no corpo é ignorado: pedir "PREMIUM" sem
            // assinar não dá desconto nenhum.
            Plano plano = conta == null ? null : Plano.de(conta.getPlano());
            if (pontosUsados > 0) {
                if (conta == null) {
                    throw new IllegalArgumentException("Para usar pontos do Clube Imperial, faça login na sua conta.");
                }
                if (pontosUsados % ClubeImperial.PONTOS_PARA_50_REAIS != 0) {
                    throw new IllegalArgumentException("Os pontos são usados em blocos de 1.000 (R$ 50 de desconto cada).");
                }
                if (pontosUsados > conta.getPontos()) {
                    throw new IllegalArgumentException("Você tem " + conta.getPontos() + " pontos — não dá para usar " + pontosUsados + ".");
                }
            }
            verificarExpiracoes();
            if (quarto.isEmManutencao() && manutencaoBloqueia(quarto, checkin)) {
                throw new IllegalStateException("O quarto " + quartoNumero + " está em manutenção e não pode ser reservado.");
            }
            if (quartoOcupado(quartoNumero, checkin, checkout, null)) {
                int alternativo = sugerirAlternativo(quarto, checkin, checkout);
                throw new QuartoOcupadoException(quartoNumero, alternativo);
            }
            Reserva reserva = new Reserva(quartoNumero, hospedeNome.trim(), checkin, checkout,
                    quarto.diariaEfetiva(), agora());
            reserva.setContaEmail(conta == null ? null : conta.getEmail());
            reserva.setHospedes(qtdHospedes);
            reserva.setAdicionalSpa(adicionalSpa);
            reserva.setAdicionalTransfer(adicionalTransfer);
            reserva.setAdicionalCafe(adicionalCafe);
            reserva.setPlano(plano == null ? null : plano.name());
            // Preço travado de cada noite (fim de semana/temporada): é ele que
            // soma o total das diárias — mudar a configuração depois não
            // repricifica esta reserva.
            reserva.setPrecosNoite(calcularPrecosNoite(quarto, checkin, checkout));
            BigDecimal descontoPlano = plano == null ? BigDecimal.ZERO
                    : reserva.totalDiarias().multiply(plano.getDesconto())
                            .setScale(2, RoundingMode.HALF_UP);
            reserva.setDescontoPlano(descontoPlano);
            reserva.setDescontoPontos(ClubeImperial.descontoPorPontos(pontosUsados));
            reserva.setPontosUsados(pontosUsados);
            if (cupomCodigo != null && !cupomCodigo.isBlank()) {
                BigDecimal baseCupom = reserva.totalDiarias().subtract(descontoPlano)
                        .max(BigDecimal.ZERO);
                ValidacaoCupom validacao = validarCupom(cupomCodigo, baseCupom);
                if (!validacao.valido()) {
                    throw new IllegalArgumentException(validacao.mensagem());
                }
                reserva.setDescontoCupom(validacao.desconto());
                reserva.setCupomCodigo(validacao.codigo());
            }
            // Desconto total nunca passa das diárias: pontos além do que falta
            // pagar são recusados (o hóspede não perde ponto à toa).
            BigDecimal restante = reserva.totalDiarias().subtract(descontoPlano)
                    .subtract(reserva.getDescontoCupom()).max(BigDecimal.ZERO);
            if (reserva.getDescontoPontos().compareTo(restante) > 0) {
                throw new IllegalArgumentException("Os pontos dariam desconto maior que as diárias ("
                        + brl(restante) + "). Use menos pontos.");
            }
            reserva.setTravaExpiraEm(agora().plus(TRAVA_MINUTOS));
            return reservasRepo.saveAndFlush(reserva);
    
        } finally {
            destravar();
        }
    }

    /**
     * Guarda o documento informado na conversa com a assistente na reserva,
     * para o check-in online já vir preenchido. O documento já vem validado
     * (CpfValidator) por quem chamou.
     */
    public Reserva anexarDocumento(Reserva reserva, String documento, String documentoTipo) {
        if (documento == null || documento.trim().length() > 30) {
            throw new IllegalArgumentException("Documento inválido — confira o CPF ou o passaporte.");
        }
        reserva.setDocumento(documento.trim());
        reserva.setDocumentoTipo("PASSAPORTE".equalsIgnoreCase(documentoTipo) ? "PASSAPORTE" : "CPF");
        return reservasRepo.save(reserva);
    }

    /** Disponibilidade de verdade para um período: usa a mesma regra da
     *  criação de reserva (todas as reservas ativas, não só a janela que o
     *  mapa expõe), e devolve o alternativo (mesmo padrão e vista primeiro).
     *  Usado pela assistente para conferir antes de pedir o resto. */
    public record Disponibilidade(int quarto, boolean disponivel, int quartoSugerido) {}

    public Disponibilidade disponibilidade(int quartoNumero, LocalDate checkin, LocalDate checkout) {
        Quarto quarto = quarto(quartoNumero)
                .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoNumero + " não existe."));
        validarPeriodo(checkin, checkout, false);
        if (checkin.isBefore(hoje())) {
            return new Disponibilidade(quartoNumero, false, -1);
        }
        verificarExpiracoes();
        if (!quartoOcupado(quartoNumero, checkin, checkout, null)) {
            return new Disponibilidade(quartoNumero, true, -1);
        }
        return new Disponibilidade(quartoNumero, false, sugerirAlternativo(quarto, checkin, checkout));
    }

    // ---- assistente: ocupação, próxima data livre, papéis da equipe ------

    /**
     * Ocupação de agora, só com contagens (sem nomes de hóspedes): quantos
     * quartos estão ocupados, taxa, chegadas e saídas de hoje e reservas
     * pagas ativas. A assistente usa para responder "quantos hóspedes tem
     * no hotel" — o sistema não guarda o nº de hóspedes por reserva, só os
     * quartos ocupados (a resposta diz isso com honestidade).
     */
    public Map<String, Object> ocupacao() {
        verificarExpiracoes();
        List<Map<String, Object>> mapa = mapaQuartos();
        long ocupados = mapa.stream().filter(m -> Boolean.TRUE.equals(m.get("ocupado"))).count();
        int total = mapa.size();
        // Taxa e livres sobre os VENDÁVEIS (77) — os 2 de apoio (101/102)
        // não entram na ocupação.
        int vendaveis = (int) mapa.stream()
                .filter(m -> Boolean.TRUE.equals(m.get("vendavel"))).count();
        int taxa = vendaveis == 0 ? 0 : (int) Math.round(ocupados * 100.0 / vendaveis);
        long ativas = reservasRepo.countByStatus(Reserva.Status.PAGA);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalQuartos", total);
        out.put("quartosVendaveis", vendaveis);
        out.put("ocupados", (int) ocupados);
        out.put("livres", vendaveis - (int) ocupados);
        out.put("taxaOcupacao", taxa);
        out.put("chegadasHoje", chegadasHoje().size());
        out.put("saidasHoje", saidasHoje().size());
        out.put("reservasAtivas", (int) ativas);
        return out;
    }

    /**
     * KPIs gerenciais por período (história 3), calculados com DADOS REAIS
     * das reservas — nunca dos indicadores semeados do painel. Períodos:
     * "hoje", "7dias" (últimos 7 dias, incluindo hoje) e "mes" (mês atual).
     * Taxa de ocupação = diárias ocupadas (estadias pagas sobrepostas ao
     * período) / diárias possíveis (quartos × dias do período).
     */
    public Map<String, Object> kpis(String periodo) {
        String p = periodo == null ? "hoje" : periodo.trim().toLowerCase();
        LocalDate fim = hoje();
        LocalDate inicio = switch (p) {
            case "hoje" -> fim;
            case "7dias" -> fim.minusDays(6);
            case "mes" -> fim.withDayOfMonth(1);
            default -> throw new IllegalArgumentException(
                    "Período inválido: use hoje, 7dias ou mes.");
        };
        long dias = ChronoUnit.DAYS.between(inicio, fim) + 1;
        int totalQuartos = listarQuartos().size();
        // Diárias possíveis = quartos VENDÁVEIS (77) × dias — apoio fora.
        int quartosVendaveis = (int) listarQuartos().stream().filter(Quarto::isVendavel).count();
        long diariasPossiveis = (long) quartosVendaveis * dias;
        // Só reservas que se sobrepõem ao período + canceladas no período.
        java.util.Map<String, Reserva> porId = new LinkedHashMap<>();
        reservasRepo.findSobrepostas(inicio, fim).forEach(r -> porId.put(r.getId(), r));
        reservasRepo.findCanceladasEntre(
                        List.of(Reserva.Status.CANCELADA, Reserva.Status.NO_SHOW),
                        inicio.atStartOfDay(ZONA).toInstant(),
                        fim.plusDays(1).atStartOfDay(ZONA).toInstant())
                .forEach(r -> porId.put(r.getId(), r));
        List<Reserva> todas = new ArrayList<>(porId.values());
        long diariasOcupadas = 0;
        for (Reserva r : todas) {
            if (r.getStatus() != Reserva.Status.PAGA && r.getStatus() != Reserva.Status.CONCLUIDA) continue;
            LocalDate ini = r.getCheckin().isBefore(inicio) ? inicio : r.getCheckin();
            LocalDate fimR = r.getCheckout().isAfter(fim.plusDays(1)) ? fim.plusDays(1) : r.getCheckout();
            long d = ChronoUnit.DAYS.between(ini, fimR);
            if (d > 0) diariasOcupadas += d;
        }
        // Ocupação nunca passa de 100% (dado antigo duplicado não infla o KPI).
        if (diariasOcupadas > diariasPossiveis) diariasOcupadas = diariasPossiveis;
        int taxa = diariasPossiveis == 0 ? 0
                : Math.min(100, (int) Math.round(diariasOcupadas * 100.0 / diariasPossiveis));
        long ativas = todas.stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA
                        && !r.getCheckin().isBefore(inicio) && !r.getCheckin().isAfter(fim))
                .count();
        long canceladas = todas.stream()
                .filter(r -> r.getStatus() == Reserva.Status.CANCELADA
                        && canceladoNoPeriodo(r, inicio, fim))
                .count();
        long noShows = todas.stream()
                .filter(r -> r.getStatus() == Reserva.Status.NO_SHOW
                        && canceladoNoPeriodo(r, inicio, fim))
                .count();
        BigDecimal receita = todas.stream()
                .filter(r -> (r.getStatus() == Reserva.Status.PAGA || r.getStatus() == Reserva.Status.CONCLUIDA)
                        && !r.getCheckin().isBefore(inicio) && !r.getCheckin().isAfter(fim))
                .map(r -> r.getValorPago() == null ? BigDecimal.ZERO : r.getValorPago())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal multas = todas.stream()
                .filter(r -> (r.getStatus() == Reserva.Status.CANCELADA || r.getStatus() == Reserva.Status.NO_SHOW)
                        && canceladoNoPeriodo(r, inicio, fim))
                .map(r -> r.getMultaCancelamento() == null ? BigDecimal.ZERO : r.getMultaCancelamento())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal reembolsos = todas.stream()
                .filter(r -> (r.getStatus() == Reserva.Status.CANCELADA || r.getStatus() == Reserva.Status.NO_SHOW)
                        && canceladoNoPeriodo(r, inicio, fim))
                .map(r -> r.getReembolsoRegistrado() == null ? BigDecimal.ZERO : r.getReembolsoRegistrado())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("periodo", p);
        out.put("inicio", inicio.toString());
        out.put("fim", fim.toString());
        out.put("dias", (int) dias);
        out.put("totalQuartos", totalQuartos);
        out.put("quartosVendaveis", quartosVendaveis);
        out.put("taxaOcupacao", taxa);
        out.put("diariasOcupadas", (int) diariasOcupadas);
        out.put("diariasPossiveis", (int) diariasPossiveis);
        out.put("reservasAtivas", (int) ativas);
        out.put("reservasCanceladas", (int) canceladas);
        out.put("reservasNoShow", (int) noShows);
        out.put("receita", receita.setScale(2, RoundingMode.HALF_UP));
        out.put("multas", multas.setScale(2, RoundingMode.HALF_UP));
        out.put("reembolsos", reembolsos.setScale(2, RoundingMode.HALF_UP));
        return out;
    }

    /** A reserva foi cancelada (ou marcada como No-Show) dentro do período? */
    private boolean canceladoNoPeriodo(Reserva r, LocalDate inicio, LocalDate fim) {
        LocalDate d = r.getCanceladoEm() == null ? null
                : r.getCanceladoEm().atZone(ZONA).toLocalDate();
        if (d == null) d = r.getCheckin(); // linhas antigas, sem data de cancelamento
        return !d.isBefore(inicio) && !d.isAfter(fim);
    }

    public record ProximaLivre(int quarto, boolean livreAgora, LocalDate proximaLivre,
                               BigDecimal diaria, LocalDate ocupadoAte, boolean emManutencao) {}

    /**
     * Quando o quarto fica livre: anda pela cadeia de reservas ativas a
     * partir de hoje (ou da data pedida). O quarto fica livre no dia do
     * check-out da última reserva da cadeia — nesse dia já dá para entrar.
     */
    public ProximaLivre proximaLivre(int numero, LocalDate aPartirDe) {
        Quarto quarto = quarto(numero)
                .orElseThrow(() -> new IllegalArgumentException("Quarto " + numero + " não existe."));
        LocalDate dia = aPartirDe == null || aPartirDe.isBefore(hoje()) ? hoje() : aPartirDe;
        if (dia.isAfter(hoje().plusDays(MAX_ANTECEDENCIA_DIAS))) {
            throw new IllegalArgumentException("Data muito distante.");
        }
        verificarExpiracoes();
        List<Reserva> ativas = reservasRepo
                .findByQuartoNumeroAndStatusInAndCheckoutAfterOrderByCheckinAsc(
                        numero, STATUS_BLOQUEANTES, dia);
        LocalDate cursor = dia;
        LocalDate ocupadoAte = null;
        for (Reserva r : ativas) {
            if (!r.getCheckin().isAfter(cursor) && cursor.isBefore(r.getCheckout())) {
                cursor = r.getCheckout();
                ocupadoAte = r.getCheckout();
            }
        }
        boolean livreAgora = cursor.equals(dia);
        // Quarto em limpeza: não está livre agora (a limpeza é de hoje);
        // a próxima data livre é amanhã, quando a limpeza já foi feita.
        if (quarto.isEmLimpeza() && livreAgora) {
            livreAgora = false;
            cursor = dia.plusDays(1);
        }
        // Quarto em manutenção: livre só depois da previsão de liberação
        // (manutencaoAte); sem previsão, sem data conhecida.
        if (quarto.isEmManutencao() && manutencaoBloqueia(quarto, dia)) {
            LocalDate libera = quarto.getManutencaoAte() == null ? null
                    : quarto.getManutencaoAte().plusDays(1);
            return new ProximaLivre(numero, false, libera, quarto.diariaEfetiva(), ocupadoAte, true);
        }
        return new ProximaLivre(numero, livreAgora, livreAgora ? null : cursor,
                quarto.diariaEfetiva(), ocupadoAte, false);
    }

    /**
     * Quartos livres num período, com preço — a assistente usa para
     * "quartos livres para 03/12 a 05/12" (mesma regra da criação).
     */
    public List<Map<String, Object>> quartosLivres(LocalDate checkin, LocalDate checkout) {
        validarPeriodo(checkin, checkout, true);
        verificarExpiracoes();
        return listarQuartos().stream()
                .filter(Quarto::isVendavel)
                .filter(q -> !quartoOcupado(q.getNumero(), checkin, checkout, null))
                .map(q -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("numero", q.getNumero());
                    m.put("tipo", q.getTipo());
                    m.put("nome", q.getNome());
                    m.put("vista", q.getVista());
                    m.put("capacidade", q.getCapacidade());
                    m.put("diaria", q.diariaEfetiva());
                    return m;
                }).toList();
    }

    /**
     * Papéis da equipe (34 cargos): login, cargo e setor. Usado pelo painel
     * da equipe e pela assistente só para responder "quantos funcionários"
     * (a assistente não entra como cargo). Logins em docs/ACESSOS.md.
     */
    public List<Map<String, Object>> papeisEquipe() {
        return contasRepo.findByTipo("STAFF").stream()
                .sorted(Comparator.comparing(Conta::getSetor).thenComparing(Conta::getCargo))
                .map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("usuario", c.getEmail());
                    m.put("cargo", c.getCargo());
                    m.put("setor", c.getSetor());
                    return m;
                }).toList();
    }

    /** Prévia de pontos: quantos pontos esta estadia vai dar no check-in. */
    public long previaPontos(Reserva reserva) {
        if (reserva.getContaEmail() == null) return 0;
        Conta conta = contasRepo.findById(reserva.getContaEmail()).orElse(null);
        if (conta == null) return 0;
        BigDecimal mult = ClubeImperial.multiplicadorEfetivo(
                conta.getPontosVitalicios(), conta.getDataNascimento(), hoje());
        return ClubeImperial.pontosPorValor(reserva.totalAPagar(), mult);
    }

    public Optional<Reserva> buscarReserva(String id) {
        verificarExpiracoes();
        return reservasRepo.findById(id);
    }

    public List<Reserva> listarReservas() {
        return listarReservas(0, 500);
    }

    /** Reservas paginadas (painel da equipe não carrega a tabela toda). */
    public List<Reserva> listarReservas(int pagina, int tamanho) {
        verificarExpiracoes();
        int tam = Math.max(1, Math.min(500, tamanho));
        return reservasRepo.findAllByOrderByCriadoEmAsc(
                PageRequest.of(Math.max(0, pagina), tam));
    }

    public long totalReservas() {
        return reservasRepo.count();
    }

    public List<Reserva> minhasReservas(String contaEmail) {
        verificarExpiracoes();
        return reservasRepo.findByContaEmailOrderByCriadoEmDesc(
                contaEmail, PageRequest.of(0, 100));
    }

    /** O quarto está ocupado nesse período por outra reserva ativa (travada, aguardando PIX ou paga)?
     *  Um quarto em "Aguardando Limpeza" também bloqueia — mas só reservas
     *  com check-in para hoje (imediatas): uma reserva futura continua
     *  valendo, porque a limpeza é feita no mesmo dia do check-out.
     *  Um quarto "Em Manutenção" bloqueia qualquer reserva, em qualquer
     *  período, até a manutenção ser encerrada. */
    /** Manutenção bloqueia check-in até a previsão (manutencaoAte); sem previsão, bloqueia tudo. */
    private boolean manutencaoBloqueia(Quarto quarto, LocalDate checkin) {
        if (!quarto.isEmManutencao()) return false;
        return quarto.getManutencaoAte() == null || !checkin.isAfter(quarto.getManutencaoAte());
    }

    private boolean quartoOcupado(int quartoNumero, LocalDate checkin, LocalDate checkout, String ignorarId) {
        Optional<Quarto> q = quarto(quartoNumero);
        if (q.isPresent() && manutencaoBloqueia(q.get(), checkin)) return true;
        // Limpeza bloqueia check-in de hoje (e o passado já é recusado antes).
        if (!checkin.isAfter(hoje()) && q.map(Quarto::isEmLimpeza).orElse(false)) return true;
        return reservasRepo.contarConflitos(quartoNumero, STATUS_BLOQUEANTES,
                ignorarId, checkin, checkout) > 0;
    }

    /** Expiração automática: trava de 15 min e PIX de 30 min cancelam sozinhos e liberam o quarto. */
    public void verificarExpiracoes() {
        travar();
        try {
            verificarExpiracoes(agora());
    
        } finally {
            destravar();
        }
    }

    /** Agendador: expira travas/PIX mesmo sem ninguém abrir o site. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void verificarExpiracoesAgendado() {
        try {
            verificarExpiracoes();
        } catch (RuntimeException e) {
            LOG.warn("Falha na expiração agendada de travas/PIX: {}", e.getMessage());
        }
    }

    public void verificarExpiracoes(Instant agora) {
        travar();
        try {
            List<Reserva> expiradas = reservasRepo.findExpiradas(
                    List.of(Reserva.Status.TRAVADA, Reserva.Status.CHECKIN_BLOQUEADO),
                    Reserva.Status.AGUARDANDO_PIX, agora);
            for (Reserva r : expiradas) {
                if (r.getStatus() == Reserva.Status.TRAVADA
                        && r.getTravaExpiraEm() != null && agora.isAfter(r.getTravaExpiraEm())) {
                    r.setStatus(Reserva.Status.CANCELADA);
                    r.setMotivoBloqueio("Trava de 15 minutos expirou sem pagamento. Quarto liberado.");
                    revogarChave(r);
                    reservasRepo.save(r);
                } else if (r.getStatus() == Reserva.Status.CHECKIN_BLOQUEADO
                        && r.getTravaExpiraEm() != null && agora.isAfter(r.getTravaExpiraEm())) {
                    // Pagamento recusado e hóspede não voltou: libera o quarto.
                    r.setStatus(Reserva.Status.CANCELADA);
                    r.setMotivoBloqueio("Pagamento recusado e a trava expirou. Quarto liberado.");
                    revogarChave(r);
                    reservasRepo.save(r);
                } else if (r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                        && r.getPixExpiraEm() != null && agora.isAfter(r.getPixExpiraEm())) {
                    // PIX pago no limite: antes de cancelar, confirma no
                    // provedor. Se já caiu, a reserva é confirmada, não cancelada.
                    if (pixJaPago(r, r.getPagamentoExternoId(), r.totalAPagar())) {
                        liberarPagamento(r, "PIX (" + pagamento.nome() + ")");
                        continue;
                    }
                    cancelarPagamentoExternoSeHouver(r);
                    r.setStatus(Reserva.Status.CANCELADA);
                    r.setMotivoBloqueio("PIX não pago em 30 minutos. Reserva cancelada e quarto liberado.");
                    revogarChave(r);
                    reservasRepo.save(r);
                }
            }
            // PIX de diferença/saldo vencido em reserva PAGA: confirma se já
            // caiu; senão limpa o PIX pendente (a reserva continua PAGA).
            for (Reserva r : reservasRepo.findPagasComPixVencido(agora)) {
                boolean mexeu = false;
                if (r.getPixDiferencaExpiraEm() != null && agora.isAfter(r.getPixDiferencaExpiraEm())
                        && r.getPixDiferencaCopiaCola() != null) {
                    if (r.getDiferencaPendente() != null && r.getDiferencaPendente().signum() > 0
                            && pixJaPago(r, r.getPixDiferencaExternoId(), r.getDiferencaPendente())) {
                        limparPixDiferenca(r);
                        quitarDiferenca(r, "PIX (" + pagamento.nome() + ")");
                    } else {
                        cancelarExterno(r.getPixDiferencaExternoId());
                        limparPixDiferenca(r);
                        mexeu = true;
                    }
                }
                if (r.getPagamentoSaldoExternoId() != null && r.getPixExpiraEm() != null
                        && agora.isAfter(r.getPixExpiraEm())) {
                    if (r.saldoRestante().signum() > 0
                            && pixJaPago(r, r.getPagamentoSaldoExternoId(), r.saldoRestante())) {
                        confirmarSaldoPix(r);
                    } else {
                        cancelarExterno(r.getPagamentoSaldoExternoId());
                        r.setPagamentoSaldoExternoId(null);
                        r.setPixCopiaCola(null);
                        r.setPixQrCodeImagem(null);
                        r.setPixExpiraEm(null);
                        mexeu = true;
                    }
                }
                if (mexeu) reservasRepo.save(r);
            }
    
        } finally {
            destravar();
        }
    }

    private void limparPixDiferenca(Reserva r) {
        r.setPixDiferencaCopiaCola(null);
        r.setPixDiferencaExpiraEm(null);
        r.setPixDiferencaQrCodeImagem(null);
        r.setPixDiferencaExternoId(null);
    }

    private void cancelarExterno(String externoId) {
        if (externoId == null || externoId.isBlank()) return;
        try {
            pagamento.cancelarPagamento(externoId);
        } catch (RuntimeException ignored) {
            // Best-effort.
        }
    }

    /**
     * Consulta o provedor: a cobrança já foi paga (mesmo depois do prazo)
     * e com o valor esperado? Valor divergente alerta a Recepção e NÃO
     * confirma. Falha de consulta devolve false (fluxo normal segue).
     */
    private boolean pixJaPago(Reserva r, String externoId, BigDecimal esperado) {
        if (externoId == null || externoId.isBlank()) return false;
        try {
            var externo = pagamento.consultarPagamento(externoId);
            if (!"RECEIVED".equals(externo.status()) && !"CONFIRMED".equals(externo.status())) {
                return false;
            }
            if (esperado != null && externo.valor() != null
                    && externo.valor().subtract(esperado).abs()
                            .compareTo(new BigDecimal("0.01")) > 0) {
                LOG.warn("PIX da reserva {} pago com valor divergente (esperado {}, veio {}).",
                        r.getId(), esperado, externo.valor());
                alertasRepo.save(new Alerta("recepcao",
                        "PIX com valor divergente na reserva " + r.getId()
                                + " (esperado " + brl(esperado) + ", recebido "
                                + brl(externo.valor()) + "). Conferir antes de confirmar.",
                        agora()));
                registrarAuditoria("sistema", "Sistema", "WEBHOOK_VALOR_DIVERGENTE",
                        "reserva:" + r.getId(), brl(esperado), brl(externo.valor()),
                        "Pagamento externo com valor diferente do esperado; não confirmado.");
                return false;
            }
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Não foi possível consultar o PIX da reserva {}: {}", r.getId(), e.getMessage());
            return false;
        }
    }

    /** Revoga a chave digital (cancelamento/no-show/conclusão). */
    private void revogarChave(Reserva r) {
        r.setChaveDigital(null);
        r.setChaveLiberada(false);
        r.setChaveExpiraEm(null);
    }

    // ---- trilha de auditoria (história 3) --------------------------------

    /**
     * Registra uma alteração crítica: quem fez, o que fez, sobre o quê,
     * valor anterior e novo (quando aplicável) e quando. Sem ator (chamada
     * interna do sistema), registra "sistema".
     */
    public Auditoria registrarAuditoria(String usuario, String cargo, String acao, String entidade,
                                        String valorAnterior, String valorNovo, String detalhes) {
        Auditoria a = new Auditoria();
        a.setQuando(agora());
        a.setUsuario(cortar(usuario == null || usuario.isBlank() ? "sistema" : usuario, 200));
        a.setCargo(cortar(cargo == null || cargo.isBlank() ? "Sistema" : cargo, 80));
        a.setAcao(cortar(acao, 60));
        a.setEntidade(cortar(entidade, 200));
        a.setValorAnterior(cortar(valorAnterior == null ? "" : valorAnterior, 200));
        a.setValorNovo(cortar(valorNovo == null ? "" : valorNovo, 200));
        a.setDetalhes(cortar(detalhes == null ? "" : detalhes, 1000));
        return auditoriasRepo.save(a);
    }

    /**
     * Solicitação de recuperação de senha (§57). NÃO reseta senha nem gera
     * token: só registra em auditoria e alerta a recepção para ajudar o
     * hóspede pelo canal cadastrado. Um alerta por e-mail a cada hora,
     * para o formulário público não virar spam na recepção.
     */
    public void registrarSolicitacaoSenha(String email) {
        String alvo = email == null ? "" : email.trim().toLowerCase();
        if (alvo.isBlank()) return;
        registrarAuditoria(alvo, "Hóspede", "ESQUECI_SENHA", "conta:" + alvo, "", "",
                "Solicitação de recuperação de senha pelo login; recepção avisada.");
        String mensagem = "Recuperação de senha solicitada para " + alvo
                + " — ajudar o hóspede pelo canal cadastrado.";
        Instant limite = agora().minus(Duration.ofHours(1));
        boolean recente = alertasRepo.existsByParaAndMensagemAndQuandoAfter(
                "recepcao", mensagem, limite);
        if (!recente) {
            alertasRepo.save(new Alerta("recepcao", mensagem, agora()));
        }
    }

    static String cortar(String texto, int max) {
        if (texto == null) return null;
        return texto.length() <= max ? texto : texto.substring(0, max);
    }

    /** Log de auditoria completo, do mais recente para o mais antigo. */
    public List<Auditoria> listarAuditoria() {
        return listarAuditoria(0, 200);
    }

    public List<Auditoria> listarAuditoria(int pagina, int tamanho) {
        int tam = Math.max(1, Math.min(200, tamanho));
        return auditoriasRepo.findAllByOrderByQuandoDesc(
                PageRequest.of(Math.max(0, pagina), tam));
    }

    // ---- política de cancelamento (história 1) ----------------------------

    /** Política vigente (cria a padrão — 48h, multa de 1 diária — na primeira vez). */
    public PoliticaCancelamento politicaCancelamento() {
        return politicaRepo.findById(1L).orElseGet(() -> {
            PoliticaCancelamento p = new PoliticaCancelamento();
            p.setId(1L);
            return politicaRepo.save(p);
        });
    }

    /**
     * Muda a política de cancelamento — só o Gerente Geral. Gera registro
     * de auditoria com os valores antigo e novo.
     */
    public PoliticaCancelamento salvarPoliticaCancelamento(String cargo, String usuario,
                                                           int janelaHoras, String modoMulta,
                                                           BigDecimal percentual) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Só o Gerente Geral pode mudar a política de cancelamento.");
        }
        if (janelaHoras < 0 || janelaHoras > 720) {
            throw new IllegalArgumentException("A janela gratuita vai de 0 a 720 horas.");
        }
        String modo = modoMulta == null ? "" : modoMulta.trim().toUpperCase();
        if (!modo.equals("PERCENTUAL") && !modo.equals("DIARIA")) {
            throw new IllegalArgumentException("Modo de multa inválido: use DIARIA ou PERCENTUAL.");
        }
        if ("PERCENTUAL".equals(modo)
                && (percentual == null || percentual.compareTo(BigDecimal.ZERO) <= 0
                    || percentual.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalArgumentException("O percentual da multa vai de 1% a 100%.");
        }
        PoliticaCancelamento p = politicaCancelamento();
        String antes = p.getJanelaGratuitaHoras() + "h / " + p.getModoMulta()
                + (p.getModoMulta().equals("PERCENTUAL") ? " " + p.getPercentualMulta() + "%" : "");
        p.setJanelaGratuitaHoras(janelaHoras);
        p.setModoMulta(modo);
        if ("PERCENTUAL".equals(modo)) p.setPercentualMulta(percentual);
        PoliticaCancelamento salva = politicaRepo.save(p);
        String depois = salva.getJanelaGratuitaHoras() + "h / " + salva.getModoMulta()
                + ("PERCENTUAL".equals(salva.getModoMulta()) ? " " + salva.getPercentualMulta() + "%" : "");
        registrarAuditoria(usuario, cargo, "POLITICA_CANCELAMENTO", "politica-cancelamento",
                antes, depois, "Política de cancelamento alterada.");
        return salva;
    }

    /** Multa, líquido e gratuidade de um cancelamento, pela política vigente. */
    public record PrevisaoCancelamento(boolean gratuita, BigDecimal multa, BigDecimal valorLiquido,
                                       BigDecimal totalPago, int janelaHoras, String modoMulta,
                                       long horasAteCheckin) {}

    public PrevisaoCancelamento calcularMulta(Reserva reserva) {
        return calcularMulta(reserva, agora());
    }

    public PrevisaoCancelamento calcularMulta(Reserva reserva, Instant momento) {
        PoliticaCancelamento p = politicaCancelamento();
        BigDecimal pago = reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago();
        // Horas até o check-in OFICIAL (14h do dia da chegada, horário de
        // Brasília) — não até a meia-noite: cancelar 50h antes das 14h é
        // gratuito (antes contava até 00h e cobrava multa indevida).
        ZonedDateTime checkinInicio = reserva.getCheckin().atTime(HORA_CHECKIN).atZone(ZONA);
        long horas = Duration.between(momento.atZone(ZONA), checkinInicio).toHours();
        boolean gratuita = horas >= p.getJanelaGratuitaHoras();
        BigDecimal multa = BigDecimal.ZERO;
        if (!gratuita && pago.signum() > 0) {
            if ("PERCENTUAL".equals(p.getModoMulta())) {
                multa = pago.multiply(p.getPercentualMulta())
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            } else {
                multa = multaUmaDiaria(reserva);
            }
            // A multa nunca passa do que foi pago.
            if (multa.compareTo(pago) > 0) multa = pago;
        }
        BigDecimal liquido = pago.subtract(multa).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        return new PrevisaoCancelamento(gratuita, multa.setScale(2, RoundingMode.HALF_UP),
                liquido, pago.setScale(2, RoundingMode.HALF_UP),
                p.getJanelaGratuitaHoras(), p.getModoMulta(), horas);
    }

    /**
     * Multa de 1 diária: primeira noite REAL (preço travado, com fim de
     * semana/temporada) líquida dos descontos proporcionais + taxa de 10%.
     * Antes era a diária base crua (sem fim de semana, sem desconto, sem taxa).
     */
    private BigDecimal multaUmaDiaria(Reserva reserva) {
        BigDecimal primeiraNoite = reserva.getPrecosNoite() == null
                || reserva.getPrecosNoite().isEmpty()
                ? (reserva.getDiaria() == null ? BigDecimal.ZERO : reserva.getDiaria())
                : reserva.getPrecosNoite().stream()
                        .min(Comparator.comparing(com.imperialpalace.model.PrecoNoite::getData))
                        .map(com.imperialpalace.model.PrecoNoite::getValor)
                        .orElse(BigDecimal.ZERO);
        BigDecimal totalDiarias = reserva.totalDiarias();
        BigDecimal subtotal = reserva.subtotalDiarias();
        BigDecimal liquida = totalDiarias.signum() > 0
                ? primeiraNoite.multiply(subtotal)
                        .divide(totalDiarias, 2, RoundingMode.HALF_UP)
                : primeiraNoite;
        return liquida.multiply(new BigDecimal("1.10")).setScale(2, RoundingMode.HALF_UP);
    }

    /** Prévia do cancelamento para a tela de confirmação (multa + líquido antes de confirmar). */
    public PrevisaoCancelamento previsaoCancelamento(String id) {
        return calcularMulta(buscarReservaOuErro(id));
    }

    /**
     * Devolve o valor líquido: no modo Asaas, tenta o reembolso de verdade
     * (best-effort — se falhar, registra 0 e o reembolso fica pendente);
     * na demonstração (ou sem cobrança externa), o valor fica só registrado,
     * sem dinheiro real envolvido.
     */
    private BigDecimal tentarReembolso(Reserva reserva, BigDecimal liquido) {
        if (liquido == null || liquido.signum() <= 0) return BigDecimal.ZERO;
        if (reserva.getPagamentoExternoId() == null || reserva.getPagamentoExternoId().isBlank()) {
            // Sem id da cobrança: na demonstração registra; com provedor
            // real NÃO finge que reembolsou — fica pendente p/ a equipe.
            return "DEMO".equals(pagamento.nome()) ? liquido : BigDecimal.ZERO;
        }
        try {
            return pagamento.reembolsar(reserva.getPagamentoExternoId(), liquido) ? liquido : BigDecimal.ZERO;
        } catch (RuntimeException e) {
            LOG.warn("Reembolso da reserva {} falhou: {}", reserva.getId(), e.getMessage());
            return BigDecimal.ZERO;
        }
    }

    /** Registra reembolso pendente + alerta quando o líquido não voltou. */
    private void registrarReembolsoPendente(Reserva reserva, BigDecimal liquido,
                                            BigDecimal reembolsado) {
        BigDecimal pendente = liquido.subtract(reembolsado).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        reserva.setReembolsoPendente(pendente);
        if (pendente.signum() > 0) {
            alertasRepo.save(new Alerta("recepcao",
                    "Reembolso pendente de " + brl(pendente) + " na reserva " + reserva.getId()
                            + " (" + reserva.getHospedeNome() + "). Processar manualmente.",
                    agora()));
            registrarAuditoria("sistema", "Sistema", "REEMBOLSO_PENDENTE",
                    "reserva:" + reserva.getId(), "", brl(pendente),
                    "Reembolso não confirmado no provedor; pendente para a equipe.");
        }
    }

    /** Cancelamento devolve os pontos usados no desconto e o uso do cupom. */
    private void devolverPontosECupom(Reserva reserva) {
        if (reserva.isPontosDebitados() && reserva.getPontosUsados() > 0
                && reserva.getContaEmail() != null) {
            contasRepo.findById(reserva.getContaEmail()).ifPresent(conta -> {
                conta.setPontos(conta.getPontos() + reserva.getPontosUsados());
                contasRepo.save(conta);
            });
            reserva.setPontosDebitados(false);
        }
        if (reserva.isCupomUsoContabilizado() && reserva.getCupomCodigo() != null) {
            cuponsRepo.findByCodigoIgnoreCase(reserva.getCupomCodigo()).ifPresent(c -> {
                c.setUsos(Math.max(0, c.getUsos() - 1));
                cuponsRepo.save(c);
            });
            reserva.setCupomUsoContabilizado(false);
        }
    }

    /** Cancela uma reserva. Se o check-in já tinha creditado pontos, eles são estornados. */
    public Reserva cancelarReserva(String id) {
        travar();
        try {
            return cancelarReserva(id, null, null);
    
        } finally {
            destravar();
        }
    }

    /**
     * Cancela uma reserva com a política de cancelamento (história 1):
     * dentro da janela gratuita, multa R$ 0,00; dentro da janela de
     * penalidade, multa de 1 diária (ou o percentual configurado) sobre o
     * valor pago, e o líquido é devolvido/registrado. Libera o quarto
     * imediatamente e gera registro de auditoria.
     */
    public Reserva cancelarReserva(String id, String usuario, String cargo) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() == Reserva.Status.CONCLUIDA) {
                throw new IllegalStateException("Esta estadia já foi concluída — não pode ser cancelada.");
            }
            if (reserva.getStatus() == Reserva.Status.CANCELADA) {
                return reserva;
            }
            if (reserva.getStatus() == Reserva.Status.NO_SHOW) {
                throw new IllegalStateException("Esta reserva já foi marcada como No-Show.");
            }
            PrevisaoCancelamento prev = calcularMulta(reserva);
            estornarPontos(reserva);
            devolverPontosECupom(reserva);
            cancelarPagamentoExternoSeHouver(reserva);
            BigDecimal reembolsado = tentarReembolso(reserva, prev.valorLiquido());
            registrarReembolsoPendente(reserva, prev.valorLiquido(), reembolsado);
            revogarChave(reserva);
            limparPixDiferenca(reserva);
            reserva.setPixCopiaCola(null);
            reserva.setPixQrCodeImagem(null);
            reserva.setPixExpiraEm(null);
            reserva.setMultaCancelamento(prev.multa());
            reserva.setReembolsoRegistrado(reembolsado);
            reserva.setCanceladoEm(agora());
            reserva.setStatus(Reserva.Status.CANCELADA);
            reserva.setMotivoBloqueio("Reserva cancelada"
                    + (prev.gratuita() ? " sem multa (dentro da janela gratuita de "
                            + prev.janelaHoras() + "h)." : " com multa de " + brl(prev.multa())
                            + " (líquido " + brl(prev.valorLiquido()) + ")."));
            Reserva salva = reservasRepo.save(reserva);
            removerTarefasAdicionais(reserva.getId());
            registrarAuditoria(usuario, cargo, "CANCELAMENTO", "reserva:" + reserva.getId(),
                    "Ativa — pago " + brl(prev.totalPago()),
                    "CANCELADA — multa " + brl(prev.multa()) + ", líquido " + brl(prev.valorLiquido()),
                    "Cancelamento da reserva do quarto " + reserva.getQuartoNumero()
                            + " (" + reserva.getHospedeNome() + ").");
            return salva;
    
        } finally {
            destravar();
        }
    }

    /**
     * Cancelamento por autoatendimento (hóspede, em "Minha estadia" ou na
     * consulta por código + e-mail): só enquanto o check-in NÃO foi feito.
     * Depois do check-in, só a Recepção cancela ("fale com a Recepção").
     */
    public Reserva cancelarReservaAutoatendimento(String id) {
        travar();
        try {
            return cancelarReservaAutoatendimento(id, null, null);
    
        } finally {
            destravar();
        }
    }

    public Reserva cancelarReservaAutoatendimento(String id, String usuario, String cargo) {
        Reserva reserva = buscarReservaOuErro(id);
        if (reserva.isCheckinFeito()) {
            throw new IllegalStateException(
                    "O check-in já foi feito — para cancelar após o check-in, fale com a Recepção.");
        }
        return cancelarReserva(id, usuario, cargo);
    }

    /**
     * No-Show (história 1): a Recepção marca uma reserva confirmada cuja
     * data de check-in expirou sem registro de entrada. Libera o quarto
     * para nova locação, aplica a multa de cancelamento tardio (1 diária
     * ou o percentual configurado) sobre o valor pago, registra o líquido
     * como reembolso e nenhum ponto é creditado (não houve check-in).
     */
    public Reserva marcarNoShow(String id, String cargo, String setor, String usuario) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeMarcarNoShow(cargo, setor)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só a Recepção pode marcar uma reserva como No-Show.");
            }
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Só uma reserva confirmada (paga) pode ser marcada como No-Show.");
            }
            if (reserva.isCheckinFeito()) {
                throw new IllegalStateException("O check-in já foi feito — não é No-Show.");
            }
            if (!reserva.getCheckin().isBefore(hoje())) {
                throw new IllegalStateException("O check-in é hoje ou no futuro — ainda dá tempo de o hóspede chegar.");
            }
            PoliticaCancelamento p = politicaCancelamento();
            BigDecimal pago = reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago();
            BigDecimal multa = BigDecimal.ZERO;
            if (pago.signum() > 0) {
                multa = "PERCENTUAL".equals(p.getModoMulta())
                        ? pago.multiply(p.getPercentualMulta()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP)
                        : multaUmaDiaria(reserva);
                if (multa.compareTo(pago) > 0) multa = pago;
            }
            BigDecimal liquido = pago.subtract(multa).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            // No-show NÃO devolve pontos usados/cupom (o quarto ficou bloqueado).
            BigDecimal reembolsado = tentarReembolso(reserva, liquido);
            registrarReembolsoPendente(reserva, liquido, reembolsado);
            revogarChave(reserva);
            reserva.setMultaCancelamento(multa.setScale(2, RoundingMode.HALF_UP));
            reserva.setReembolsoRegistrado(reembolsado);
            reserva.setCanceladoEm(agora());
            reserva.setNoShowEm(agora());
            reserva.setNoShowPor(cargo + " (" + usuario + ")");
            reserva.setStatus(Reserva.Status.NO_SHOW);
            reserva.setMotivoBloqueio("No-Show: o hóspede não compareceu no check-in de "
                    + dataBr(reserva.getCheckin()) + ". Multa de " + brl(multa)
                    + " (líquido " + brl(liquido) + ").");
            Reserva salva = reservasRepo.save(reserva);
            removerTarefasAdicionais(reserva.getId());
            alertasRepo.save(new Alerta("recepcao",
                    "No-Show no quarto " + reserva.getQuartoNumero() + " — reserva "
                            + reserva.getId() + " (" + reserva.getHospedeNome() + ") sem check-in em "
                            + dataBr(reserva.getCheckin()) + ". Quarto liberado, multa de "
                            + brl(multa) + " aplicada.", agora()));
            registrarAuditoria(usuario, cargo, "NO_SHOW", "reserva:" + reserva.getId(),
                    "PAGA — pago " + brl(pago),
                    "NO_SHOW — multa " + brl(multa) + ", líquido " + brl(liquido),
                    "No-Show da reserva do quarto " + reserva.getQuartoNumero()
                            + " (" + reserva.getHospedeNome() + ").");
            return salva;
    
        } finally {
            destravar();
        }
    }

    /**
     * Consulta pública por código + e-mail (história 3a): o código e o
     * e-mail têm que bater EXATAMENTE com a reserva. Código errado OU
     * e-mail errado devolvem o mesmo 404, sem revelar qual falhou.
     */
    public Reserva consultarReserva(String codigo, String email) {
        verificarExpiracoes();
        Reserva reserva = codigo == null ? null
                : reservasRepo.findById(codigo.trim()).orElse(null);
        if (reserva == null || reserva.getContaEmail() == null || email == null
                || !reserva.getContaEmail().equalsIgnoreCase(email.trim())) {
            throw new com.imperialpalace.web.ReservaNaoEncontradaException();
        }
        return reserva;
    }

    public record AlteracaoResult(boolean conflito, String mensagem,
                                  Integer quartoSugerido, Reserva reserva,
                                  BigDecimal novoTotal, BigDecimal diferenca) {}

    /**
     * Alterar as datas da reserva (história 3b): só reserva PAGA e sem
     * check-in feito. Valida datas (nada no passado, check-out depois do
     * check-in) e conflito — se o mesmo quarto estiver ocupado no novo
     * período, devolve conflito com outro quarto sugerido (mesma regra da
     * criação); aceitar a troca é chamar de novo com aceitarTrocaPara.
     * Recalcula o total (diárias × novas noites + 10% + adicionais, com o
     * café recalculado para as novas noites) e a diferença: mais caro gera
     * diferencaPendente (a pagar); mais barato vira crédito no extrato.
     */
    public AlteracaoResult alterarDatas(String id, LocalDate novoCheckin,
                                       LocalDate novoCheckout, Integer aceitarTrocaPara) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Só é possível alterar as datas de uma reserva paga e ativa.");
            }
            if (reserva.isCheckinFeito()) {
                throw new IllegalStateException(
                        "O check-in já foi feito — para alterar as datas, fale com a Recepção.");
            }
            validarPeriodo(novoCheckin, novoCheckout, true);
            int quartoAlvo = aceitarTrocaPara != null ? aceitarTrocaPara : reserva.getQuartoNumero();
            Quarto alvo = quarto(quartoAlvo)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoAlvo + " não existe."));
            if (reserva.getHospedes() > alvo.getCapacidade()) {
                throw new IllegalArgumentException("O quarto " + quartoAlvo + " é para até "
                        + alvo.getCapacidade() + " hóspedes — a reserva tem "
                        + reserva.getHospedes() + ".");
            }
            if (quartoOcupado(quartoAlvo, novoCheckin, novoCheckout, reserva.getId())) {
                if (aceitarTrocaPara == null) {
                    int sugerido = quarto(reserva.getQuartoNumero())
                            .map(q -> sugerirAlternativo(q, novoCheckin, novoCheckout))
                            .orElse(-1);
                    String mensagem = sugerido > 0
                            ? "O " + reserva.getQuartoNumero() + " está ocupado nesse período. Quer mudar para o " + sugerido + "?"
                            : "O " + reserva.getQuartoNumero() + " está ocupado nesse período e não há outro quarto livre. Fale com a recepção.";
                    return new AlteracaoResult(true, mensagem, sugerido > 0 ? sugerido : null,
                            reserva, reserva.totalAPagar(), BigDecimal.ZERO);
                }
                throw new IllegalStateException("O quarto " + aceitarTrocaPara + " também está ocupado nesse período.");
            }
            String datasAntigas = reserva.getCheckin() + " → " + reserva.getCheckout()
                    + " (quarto " + reserva.getQuartoNumero() + ")";
            if (aceitarTrocaPara != null && aceitarTrocaPara != reserva.getQuartoNumero()) {
                int antigo = reserva.getQuartoNumero();
                reserva.setQuartoNumero(aceitarTrocaPara);
                // Quarto novo = chave nova (a antiga não abre mais nada).
                reserva.setChaveDigital("IP-" + aceitarTrocaPara + "-"
                        + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase());
                reserva.setChaveLiberada(false);
                alertasRepo.save(new Alerta("mensageiro",
                        "Vá ao quarto " + antigo + " às 11h ajudar o cliente a levar as malas para o quarto "
                                + aceitarTrocaPara + " (alteração de datas).",
                        agora()));
            }
            reserva.setCheckin(novoCheckin);
            reserva.setCheckout(novoCheckout);
            // As noites novas têm preço novo (fim de semana/temporada do
            // período novo, no quarto de destino quando houve troca).
            Quarto quartoAlvoObj = quarto(quartoAlvo)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoAlvo + " não existe."));
            reserva.setPrecosNoite(calcularPrecosNoite(quartoAlvoObj, novoCheckin, novoCheckout));
            // O desconto do plano acompanha as diárias novas (sem plano = sem desconto).
            Plano plano = Plano.de(reserva.getPlano());
            reserva.setDescontoPlano(plano == null ? BigDecimal.ZERO
                    : reserva.totalDiarias().multiply(plano.getDesconto())
                            .setScale(2, RoundingMode.HALF_UP));
            recalcularDescontoCupom(reserva);
            BigDecimal novoTotal = reserva.totalAPagar();
            // Diferença sempre líquida do que já foi pago: mais caro → a pagar;
            // mais barato → crédito (abate o saldo do check-out).
            BigDecimal saldoCredor = (reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago())
                    .subtract(novoTotal);
            BigDecimal diferenca;
            if (saldoCredor.signum() >= 0) {
                reserva.setCreditoAlteracao(saldoCredor.setScale(2, RoundingMode.HALF_UP));
                reserva.setDiferencaPendente(BigDecimal.ZERO);
                diferenca = saldoCredor.negate().setScale(2, RoundingMode.HALF_UP);
            } else {
                reserva.setCreditoAlteracao(BigDecimal.ZERO);
                reserva.setDiferencaPendente(saldoCredor.negate().setScale(2, RoundingMode.HALF_UP));
                diferenca = saldoCredor.negate().setScale(2, RoundingMode.HALF_UP);
            }
            reserva.setChaveExpiraEm(novoCheckout.atTime(14, 0).atZone(ZONA).toInstant());
            reservasRepo.save(reserva);
            registrarAuditoria(reserva.getContaEmail(), "Hóspede", "ALTERAR_DATAS",
                    "reserva:" + reserva.getId(), datasAntigas,
                    novoCheckin + " → " + novoCheckout + " (quarto " + quartoAlvo + ")",
                    "Datas alteradas; novo total " + brl(novoTotal) + ".");
            String mensagem;
            if (diferenca.signum() > 0) {
                mensagem = "Datas alteradas para " + novoCheckin + " → " + novoCheckout
                        + ". Novo total " + brl(novoTotal) + " — diferença de " + brl(diferenca) + " a pagar.";
            } else if (diferenca.signum() < 0) {
                mensagem = "Datas alteradas para " + novoCheckin + " → " + novoCheckout
                        + ". Novo total " + brl(novoTotal) + " — crédito de " + brl(diferenca.negate())
                        + " no extrato (abate o saldo do check-out).";
            } else {
                mensagem = "Datas alteradas para " + novoCheckin + " → " + novoCheckout
                        + ". O total continua " + brl(novoTotal) + ".";
            }
            return new AlteracaoResult(false, mensagem, null, reserva, novoTotal, diferenca);
    
        } finally {
            destravar();
        }
    }

    private String brl(BigDecimal valor) {
        return java.text.NumberFormat.getCurrencyInstance(new java.util.Locale("pt", "BR"))
                .format(valor);
    }

    private void estornarPontos(Reserva reserva) {
        long creditados = reserva.getPontosCreditadosBase() + reserva.getPontosCreditadosConsumo();
        if (creditados <= 0 || reserva.getContaEmail() == null) return;
        contasRepo.findById(reserva.getContaEmail()).ifPresent(conta -> {
            conta.setPontos(Math.max(0, conta.getPontos() - creditados));
            conta.setPontosVitalicios(Math.max(0, conta.getPontosVitalicios() - creditados));
            contasRepo.save(conta);
        });
        reserva.setPontosCreditadosBase(0);
        reserva.setPontosCreditadosConsumo(0);
    }

    // ---- pagamento ------------------------------------------------------

    private int validarParcelas(int parcelas) {
        if (parcelas < 1 || parcelas > 12) {
            throw new IllegalArgumentException("As parcelas vão de 1 a 12.");
        }
        return parcelas;
    }

    /** Valida titular/validade/CVV ANTES de cobrar (string longa não derruba depois). */
    private void validarDadosCartao(String nomeTitular, String validade, String cvv) {
        if (nomeTitular != null && nomeTitular.length() > 120) {
            throw new IllegalArgumentException("Nome do titular longo demais.");
        }
        if (validade != null && !validade.isBlank()) {
            String v = validade.trim();
            if (!v.matches("(0[1-9]|1[0-2])/\\d{2,4}")) {
                throw new IllegalArgumentException("Validade do cartão inválida (use MM/AA).");
            }
            // Cartão vencido não paga nem fica salvo: a tela já recusa a
            // validade passada — o backend confere a mesma regra.
            int mes = Integer.parseInt(v.substring(0, 2));
            int ano = Integer.parseInt(v.substring(3));
            if (ano < 100) ano += 2000;
            if (java.time.YearMonth.of(ano, mes).isBefore(java.time.YearMonth.from(hoje()))) {
                throw new IllegalArgumentException("Cartão vencido — confira a validade (MM/AA).");
            }
        }
        if (cvv != null && !cvv.isBlank() && !cvv.trim().matches("\\d{3,4}")) {
            throw new IllegalArgumentException("CVV inválido.");
        }
    }

    private void exigirPagavel(Reserva reserva) {
        if (reserva.getStatus() == Reserva.Status.CANCELADA
                || reserva.getStatus() == Reserva.Status.CONCLUIDA
                || reserva.getStatus() == Reserva.Status.NO_SHOW) {
            throw new IllegalStateException("Reserva " + reserva.getStatus()
                    + " — não é possível pagar.");
        }
    }

    private boolean jaPagaSemDiferenca(Reserva reserva) {
        return reserva.getStatus() == Reserva.Status.PAGA
                && (reserva.getDiferencaPendente() == null
                        || reserva.getDiferencaPendente().signum() <= 0);
    }

    /**
     * Revalida o cupom na hora de pagar: se expirou/estourou o limite
     * depois da criação (fora da trava de 15 min), o desconto sai e o
     * hóspede confirma o novo total antes de qualquer cobrança.
     */
    private void revalidarCupomPagamento(Reserva reserva) {
        if (reserva.getCupomCodigo() == null || reserva.getDescontoCupom().signum() <= 0) return;
        if (reserva.getTravaExpiraEm() != null && agora().isBefore(reserva.getTravaExpiraEm())) return;
        BigDecimal base = reserva.totalDiarias().subtract(reserva.getDescontoPlano())
                .max(BigDecimal.ZERO);
        ValidacaoCupom v = validarCupom(reserva.getCupomCodigo(), base);
        if (!v.valido()) {
            reserva.setDescontoCupom(BigDecimal.ZERO);
            String codigo = reserva.getCupomCodigo();
            reserva.setCupomCodigo(null);
            reservasRepo.save(reserva);
            throw new IllegalStateException("O cupom " + codigo + " não vale mais ("
                    + v.mensagem() + ") Novo total: " + brl(reserva.totalAPagar())
                    + ". Confirme o pagamento com o novo valor.");
        }
        if (v.desconto().compareTo(reserva.getDescontoCupom()) != 0) {
            reserva.setDescontoCupom(v.desconto());
            reservasRepo.save(reserva);
        }
    }

    public Reserva pagarCartao(String id, String numeroCartao, int parcelas) {
        travar();
        try {
            return pagarCartao(id, numeroCartao, parcelas, null);
    
        } finally {
            destravar();
        }
    }

    /** Paga com cartão. Se salvarCartao=true, guarda o cartão (só bandeira + últimos 4). */
    public Reserva pagarCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao) {
        travar();
        try {
            return pagarCartao(id, numeroCartao, parcelas, salvarCartao, null, null, null, null);
    
        } finally {
            destravar();
        }
    }

    /**
     * Paga com cartão, com os dados completos (nome, validade e CVV — só
     * vivem na memória da requisição; o Asaas tokeniza no servidor).
     * `remoteIp` é o IP do dispositivo do pagador (o Asaas exige).
     */
    public Reserva pagarCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao,
                               String nomeTitular, String validade, String cvv, String remoteIp) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirPagavel(reserva);
            parcelas = validarParcelas(parcelas);
            validarDadosCartao(nomeTitular, validade, cvv);
            // Reserva já paga com diferença pendente: cobra só a diferença.
            if (reserva.getStatus() == Reserva.Status.PAGA
                    && reserva.getDiferencaPendente() != null
                    && reserva.getDiferencaPendente().signum() > 0) {
                return pagarDiferencaCartao(id, numeroCartao, parcelas, salvarCartao,
                        nomeTitular, validade, cvv, remoteIp);
            }
            // Já paga e sem diferença: idempotente — não cobra de novo nem
            // troca a chave (clique duplo/retry seguro).
            if (jaPagaSemDiferenca(reserva)) return reserva;
            revalidarCupomPagamento(reserva);
            if (reserva.totalAPagar().signum() <= 0) {
                liberarPagamento(reserva, "Sem valor a pagar");
                return reserva;
            }
            String digitos = numeroCartao == null ? "" : numeroCartao.replaceAll("\\D", "");
            if (!DemoPaymentProvider.luhnValido(digitos)) {
                throw new IllegalArgumentException(erroCartaoInvalido());
            }
            String ultimos4 = digitos.substring(digitos.length() - 4);
            PaymentProvider.CartaoDados dados = new PaymentProvider.CartaoDados(
                    numeroCartao, nomeTitular == null || nomeTitular.isBlank()
                    ? reserva.getHospedeNome() : nomeTitular.trim(), validade, cvv);
            // Pagando no cartão com PIX pendente: cancela a cobrança PIX antes
            // para não pagar duas vezes.
            if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX) {
                cancelarExterno(reserva.getPagamentoExternoId());
                reserva.setPagamentoExternoId(null);
                reserva.setPixCopiaCola(null);
                reserva.setPixQrCodeImagem(null);
                reserva.setPixExpiraEm(null);
            }
            PaymentProvider.PaymentResult resultado =
                    pagamento.cobrarCartaoDados(id, reserva.totalAPagar(), dados,
                            pagadorDe(reserva, remoteIp), parcelas);
            if (!resultado.aprovado()) {
                // Trava de calote: cartão recusado bloqueia check-in e chave;
                // a trava renova por 15 min para o hóspede tentar de novo.
                reserva.setStatus(Reserva.Status.CHECKIN_BLOQUEADO);
                reserva.setMotivoBloqueio(cortar(resultado.motivo(), 1000));
                reserva.setTravaExpiraEm(agora().plus(TRAVA_MINUTOS));
                return reservasRepo.save(reserva);
            }
            guardarClienteExterno(reserva, resultado);
            if (resultado.pagamentoExternoId() != null) {
                // Id da cobrança do cartão: é ele que permite reembolsar depois.
                reserva.setPagamentoExternoId(resultado.pagamentoExternoId());
            }
            if (Boolean.TRUE.equals(salvarCartao) && reserva.getContaEmail() != null) {
                try {
                    salvarCartao(reserva.getContaEmail(), numeroCartao, dados.titular(),
                            validade, resultado.cartaoToken());
                } catch (RuntimeException e) {
                    LOG.warn("Pagamento aprovado, mas salvar cartão falhou: {}", e.getMessage());
                }
            }
            liberarPagamento(reserva, "Cartão •••• " + ultimos4 + " em " + parcelas + "x");
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Paga com um cartão já salvo na conta (só bandeira + últimos 4 vão para o provedor). */
    public Reserva pagarComCartaoSalvo(String id, long cartaoId, int parcelas) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirPagavel(reserva);
            parcelas = validarParcelas(parcelas);
            if (reserva.getStatus() == Reserva.Status.PAGA
                    && reserva.getDiferencaPendente() != null
                    && reserva.getDiferencaPendente().signum() > 0) {
                return pagarDiferencaCartaoSalvo(id, cartaoId, parcelas);
            }
            if (jaPagaSemDiferenca(reserva)) return reserva;
            revalidarCupomPagamento(reserva);
            CartaoSalvo cartao = cartaoDoDono(reserva, cartaoId);
            if (reserva.totalAPagar().signum() <= 0) {
                liberarPagamento(reserva, "Sem valor a pagar");
                return reserva;
            }
            if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX) {
                cancelarExterno(reserva.getPagamentoExternoId());
                reserva.setPagamentoExternoId(null);
                reserva.setPixCopiaCola(null);
                reserva.setPixQrCodeImagem(null);
                reserva.setPixExpiraEm(null);
            }
            PaymentProvider.PaymentResult resultado = cobrarCartaoSalvo(
                    id, reserva.totalAPagar(), cartao, reserva, parcelas);
            if (!resultado.aprovado()) {
                reserva.setStatus(Reserva.Status.CHECKIN_BLOQUEADO);
                reserva.setMotivoBloqueio(cortar(resultado.motivo(), 1000));
                reserva.setTravaExpiraEm(agora().plus(TRAVA_MINUTOS));
                return reservasRepo.save(reserva);
            }
            guardarClienteExterno(reserva, resultado);
            if (resultado.pagamentoExternoId() != null) {
                reserva.setPagamentoExternoId(resultado.pagamentoExternoId());
            }
            liberarPagamento(reserva, cartao.getBandeira() + " •••• " + cartao.getUltimos4()
                    + " em " + parcelas + "x");
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Cartão salvo SÓ do dono da reserva (anti-IDOR em todos os caminhos). */
    private CartaoSalvo cartaoDoDono(Reserva reserva, long cartaoId) {
        CartaoSalvo cartao = cartoesRepo.findById(cartaoId)
                .orElseThrow(() -> new IllegalArgumentException("Cartão salvo não encontrado."));
        if (reserva.getContaEmail() == null
                || !reserva.getContaEmail().equalsIgnoreCase(cartao.getContaEmail())) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Este cartão não pertence a esta reserva.");
        }
        return cartao;
    }

    private PaymentProvider.PaymentResult cobrarCartaoSalvo(String id, BigDecimal valor,
            CartaoSalvo cartao, Reserva reserva, int parcelas) {
        if (cartao.getTokenAsaas() != null && !cartao.getTokenAsaas().isBlank()) {
            return pagamento.cobrarCartaoToken(id, valor, cartao.getTokenAsaas(),
                    pagadorDe(reserva, null), parcelas);
        }
        if ("ASAAS".equals(pagamento.nome())) {
            throw new IllegalStateException(
                    "Este cartão salvo não tem token Asaas — digite o número do cartão para pagar.");
        }
        return pagamento.cobrarCartao(id, valor, cartao.getUltimos4(), parcelas);
    }

    public Reserva gerarPix(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirPagavel(reserva);
            if (reserva.getStatus() == Reserva.Status.PAGA
                    && reserva.getDiferencaPendente() != null
                    && reserva.getDiferencaPendente().signum() > 0) {
                return gerarPixDiferenca(id);
            }
            if (jaPagaSemDiferenca(reserva)) return reserva;
            // PIX já vigente: devolve o mesmo (não cria cobrança nova a cada clique).
            if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX
                    && reserva.getPixCopiaCola() != null
                    && reserva.getPixExpiraEm() != null
                    && agora().isBefore(reserva.getPixExpiraEm())) {
                return reserva;
            }
            revalidarCupomPagamento(reserva);
            if (reserva.totalAPagar().signum() <= 0) {
                liberarPagamento(reserva, "Sem valor a pagar");
                return reserva;
            }
            PaymentProvider.PaymentResult resultado =
                    pagamento.criarPix(id, reserva.totalAPagar(), pagadorDe(reserva, null));
            if (!resultado.aprovado()) {
                throw new IllegalStateException("Não consegui gerar o PIX: " + resultado.motivo());
            }
            guardarClienteExterno(reserva, resultado);
            reserva.setStatus(Reserva.Status.AGUARDANDO_PIX);
            reserva.setPixCopiaCola(resultado.pixCopiaCola());
            reserva.setPixQrCodeImagem(resultado.pixQrCodeImagem());
            reserva.setPagamentoExternoId(resultado.pagamentoExternoId());
            reserva.setPixExpiraEm(agora().plus(PIX_MINUTOS));
            reserva.setPagoCom("PIX (aguardando pagamento)");
            return reservasRepo.save(reserva);
    
        } finally {
            destravar();
        }
    }

    /** Demonstração: simula a confirmação do PIX (no modo real, quem confirma é o polling/webhook). */
    public Reserva simularPixPago(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getPagamentoExternoId() != null && !reserva.getPagamentoExternoId().isBlank()) {
                throw new IllegalStateException(
                        "PIX real via Asaas — a confirmação é automática após o pagamento. "
                        + "Use o botão \"Já paguei\" para verificar.");
            }
            // PIX da diferença (reserva continua PAGA): confirma só a diferença.
            if (reserva.getStatus() == Reserva.Status.PAGA
                    && reserva.getPixDiferencaCopiaCola() != null) {
                return simularPixDiferencaPago(id);
            }
            verificarExpiracoes();
            if (reserva.getStatus() == Reserva.Status.CANCELADA) {
                throw new IllegalStateException("PIX expirou (30 min). A reserva foi cancelada — gere uma nova reserva.");
            }
            if (reserva.getStatus() != Reserva.Status.AGUARDANDO_PIX) {
                throw new IllegalStateException("Não há PIX aguardando pagamento para esta reserva.");
            }
            liberarPagamento(reserva, "PIX (demonstração)");
            return reserva;
    
        } finally {
            destravar();
        }
    }

    // ---- pagamento da diferença (alteração de datas para período mais caro) ----

    /** Paga só a diferença com cartão (reserva já PAGA: não gera nova chave). */
    public Reserva pagarDiferencaCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao) {
        travar();
        try {
            return pagarDiferencaCartao(id, numeroCartao, parcelas, salvarCartao, null, null, null, null);
    
        } finally {
            destravar();
        }
    }

    /** Paga só a diferença com cartão, com os dados completos (Asaas tokeniza no servidor). */
    public Reserva pagarDiferencaCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao,
                                       String nomeTitular, String validade, String cvv, String remoteIp) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirPagavel(reserva);
            parcelas = validarParcelas(parcelas);
            validarDadosCartao(nomeTitular, validade, cvv);
            BigDecimal diferenca = reserva.getDiferencaPendente() == null
                    ? BigDecimal.ZERO : reserva.getDiferencaPendente();
            if (diferenca.signum() <= 0) {
                throw new IllegalStateException("Não há diferença a pagar nesta reserva.");
            }
            String digitos = numeroCartao == null ? "" : numeroCartao.replaceAll("\\D", "");
            if (!DemoPaymentProvider.luhnValido(digitos)) {
                throw new IllegalArgumentException(erroCartaoInvalido());
            }
            String ultimos4 = digitos.substring(digitos.length() - 4);
            PaymentProvider.CartaoDados dados = new PaymentProvider.CartaoDados(
                    numeroCartao, nomeTitular == null || nomeTitular.isBlank()
                    ? reserva.getHospedeNome() : nomeTitular, validade, cvv);
            PaymentProvider.PaymentResult resultado =
                    pagamento.cobrarCartaoDados(id, diferenca, dados,
                            pagadorDe(reserva, remoteIp), parcelas);
            if (!resultado.aprovado()) {
                throw new IllegalStateException("Pagamento da diferença recusado: " + resultado.motivo());
            }
            guardarClienteExterno(reserva, resultado);
            if (Boolean.TRUE.equals(salvarCartao) && reserva.getContaEmail() != null) {
                salvarCartao(reserva.getContaEmail(), numeroCartao, dados.titular(),
                        validade, resultado.cartaoToken());
            }
            quitarDiferenca(reserva, "Cartão •••• " + ultimos4 + " em " + parcelas + "x");
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Paga só a diferença com um cartão já salvo na conta. */
    public Reserva pagarDiferencaCartaoSalvo(String id, long cartaoId, int parcelas) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirPagavel(reserva);
            parcelas = validarParcelas(parcelas);
            BigDecimal diferenca = reserva.getDiferencaPendente() == null
                    ? BigDecimal.ZERO : reserva.getDiferencaPendente();
            if (diferenca.signum() <= 0) {
                throw new IllegalStateException("Não há diferença a pagar nesta reserva.");
            }
            CartaoSalvo cartao = cartaoDoDono(reserva, cartaoId);
            PaymentProvider.PaymentResult resultado = cobrarCartaoSalvo(
                    id, diferenca, cartao, reserva, parcelas);
            if (!resultado.aprovado()) {
                throw new IllegalStateException("Pagamento da diferença recusado: " + resultado.motivo());
            }
            guardarClienteExterno(reserva, resultado);
            quitarDiferenca(reserva, cartao.getBandeira() + " •••• " + cartao.getUltimos4()
                    + " em " + parcelas + "x");
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Gera o PIX só da diferença (30 min; a reserva continua PAGA). */
    public Reserva gerarPixDiferenca(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirPagavel(reserva);
            if (reserva.getPixDiferencaCopiaCola() != null
                    && reserva.getPixDiferencaExpiraEm() != null
                    && agora().isBefore(reserva.getPixDiferencaExpiraEm())) {
                return reserva;
            }
            BigDecimal diferenca = reserva.getDiferencaPendente() == null
                    ? BigDecimal.ZERO : reserva.getDiferencaPendente();
            if (diferenca.signum() <= 0) {
                throw new IllegalStateException("Não há diferença a pagar nesta reserva.");
            }
            PaymentProvider.PaymentResult resultado =
                    pagamento.criarPix(id, diferenca, pagadorDe(reserva, null));
            if (!resultado.aprovado()) {
                throw new IllegalStateException("Não consegui gerar o PIX: " + resultado.motivo());
            }
            guardarClienteExterno(reserva, resultado);
            reserva.setPixDiferencaCopiaCola(resultado.pixCopiaCola());
            reserva.setPixDiferencaQrCodeImagem(resultado.pixQrCodeImagem());
            reserva.setPixDiferencaExternoId(resultado.pagamentoExternoId());
            reserva.setPixDiferencaExpiraEm(agora().plus(PIX_MINUTOS));
            return reservasRepo.save(reserva);
    
        } finally {
            destravar();
        }
    }

    /** Demonstração: confirma o PIX da diferença (no modo real, pelo polling/webhook). */
    public Reserva simularPixDiferencaPago(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getPixDiferencaExternoId() != null && !reserva.getPixDiferencaExternoId().isBlank()) {
                throw new IllegalStateException(
                        "PIX real via Asaas — a confirmação é automática após o pagamento. "
                        + "Use o botão \"Já paguei\" para verificar.");
            }
            if (reserva.getPixDiferencaCopiaCola() == null) {
                throw new IllegalStateException("Não há PIX de diferença aguardando pagamento para esta reserva.");
            }
            if (reserva.getPixDiferencaExpiraEm() != null
                    && agora().isAfter(reserva.getPixDiferencaExpiraEm())) {
                reserva.setPixDiferencaCopiaCola(null);
                reserva.setPixDiferencaExpiraEm(null);
                reservasRepo.save(reserva);
                throw new IllegalStateException("O PIX da diferença expirou (30 min) — gere outro.");
            }
            reserva.setPixDiferencaCopiaCola(null);
            reserva.setPixDiferencaExpiraEm(null);
            reserva.setPixDiferencaQrCodeImagem(null);
            reserva.setPixDiferencaExternoId(null);
            quitarDiferenca(reserva, "PIX (demonstração)");
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Quita a diferença da alteração de datas: soma ao valor pago, sem gerar nova chave. */
    private void quitarDiferenca(Reserva reserva, String meio) {
        BigDecimal diferenca = reserva.getDiferencaPendente() == null
                ? BigDecimal.ZERO : reserva.getDiferencaPendente();
        if (diferenca.signum() <= 0) return;
        limparPixDiferenca(reserva);
        reserva.setValorPago((reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago())
                .add(diferenca));
        reserva.setDiferencaPendente(BigDecimal.ZERO);
        reserva.setCreditoAlteracao(BigDecimal.ZERO);
        reserva.setPagoCom((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ")
                + "Diferença " + brl(diferenca) + " (" + meio + ")");
        reservasRepo.save(reserva);
        registrarAuditoria(reserva.getContaEmail(), "Hóspede", "PAGAMENTO_DIFERENCA",
                "reserva:" + reserva.getId(), "", brl(diferenca),
                "Diferença paga via " + meio + ".");
        if (reserva.getContaEmail() != null) {
            notificar(reserva.getContaEmail(), "Diferença paga",
                    "A diferença de " + brl(diferenca) + " da alteração de datas do quarto "
                            + reserva.getQuartoNumero() + " foi paga.", "estadia");
        }
    }

    /**
     * Confirma pagamento externo já verificado (assinatura + consulta na
     * API do provedor feita pelo controller): confere estado e VALOR
     * antes de liberar. Reserva cancelada/concluída NÃO confirma — alerta
     * a Recepção para reembolsar/conciliar.
     */
    public Reserva confirmarPagamentoExterno(String reservaId, String pagamentoExternoId,
                                             BigDecimal valorPago, String meio) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(reservaId);
            if (reserva.getStatus() == Reserva.Status.CANCELADA
                    || reserva.getStatus() == Reserva.Status.CONCLUIDA
                    || reserva.getStatus() == Reserva.Status.NO_SHOW) {
                alertasRepo.save(new Alerta("recepcao",
                        "Pagamento externo recebido para reserva " + reserva.getStatus()
                                + " (" + reservaId + ", " + brl(valorPago)
                                + "). Não confirmado — verificar reembolso.", agora()));
                registrarAuditoria("sistema", "Sistema", "WEBHOOK_RESERVA_TERMINAL",
                        "reserva:" + reservaId, "", brl(valorPago),
                        "Webhook de pagamento para reserva terminal; não confirmado.");
                return reserva;
            }
            if (jaPagaSemDiferenca(reserva)) return reserva;
            if (reserva.getStatus() == Reserva.Status.PAGA
                    && reserva.getDiferencaPendente() != null
                    && reserva.getDiferencaPendente().signum() > 0) {
                if (!valorConfere(valorPago, reserva.getDiferencaPendente())) {
                    alertarValorDivergente(reserva, reserva.getDiferencaPendente(), valorPago);
                    return reserva;
                }
                limparPixDiferenca(reserva);
                quitarDiferenca(reserva, meio);
                return reserva;
            }
            if (!valorConfere(valorPago, reserva.totalAPagar())) {
                alertarValorDivergente(reserva, reserva.totalAPagar(), valorPago);
                return reserva;
            }
            if (pagamentoExternoId != null && !pagamentoExternoId.isBlank()) {
                reserva.setPagamentoExternoId(pagamentoExternoId);
            }
            liberarPagamento(reserva, meio);
            return reserva;
    
        } finally {
            destravar();
        }
    }

    private boolean valorConfere(BigDecimal veio, BigDecimal esperado) {
        return veio == null || esperado == null
                || veio.subtract(esperado).abs().compareTo(new BigDecimal("0.01")) <= 0;
    }

    private void alertarValorDivergente(Reserva reserva, BigDecimal esperado, BigDecimal veio) {
        alertasRepo.save(new Alerta("recepcao",
                "Pagamento com valor divergente na reserva " + reserva.getId()
                        + " (esperado " + brl(esperado) + ", recebido " + brl(veio)
                        + "). Não confirmado — conferir.", agora()));
        registrarAuditoria("sistema", "Sistema", "WEBHOOK_VALOR_DIVERGENTE",
                "reserva:" + reserva.getId(), brl(esperado), brl(veio),
                "Valor do pagamento externo diferente do esperado; não confirmado.");
    }

    /** Compatibilidade interna: confirma pelo id (controller valida antes). */
    public Reserva confirmarPagamentoWebhook(String reservaId) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(reservaId);
            if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX
                    || reserva.getStatus() == Reserva.Status.TRAVADA) {
                liberarPagamento(reserva, "Mercado Pago (webhook)");
            }
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /**
     * Polling de status (site chama a cada 15 s na aba PIX): consulta o
     * provedor conferindo VALOR antes de confirmar. No modo demonstração
     * só devolve o estado atual.
     */
    public Map<String, Object> consultarStatusPagamento(String id) {
        travar();
        try {
            verificarExpiracoes();
            Reserva reserva = buscarReservaOuErro(id);
            boolean pago = false;
            if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX
                    && reserva.getPagamentoExternoId() != null) {
                if (pixJaPago(reserva, reserva.getPagamentoExternoId(), reserva.totalAPagar())) {
                    liberarPagamento(reserva, "PIX (" + pagamento.nome() + ")");
                    pago = true;
                }
            } else if (reserva.isPago() && reserva.getPixDiferencaExternoId() != null
                    && reserva.getDiferencaPendente() != null
                    && reserva.getDiferencaPendente().signum() > 0) {
                if (pixJaPago(reserva, reserva.getPixDiferencaExternoId(),
                        reserva.getDiferencaPendente())) {
                    limparPixDiferenca(reserva);
                    quitarDiferenca(reserva, "PIX (" + pagamento.nome() + ")");
                    pago = true;
                }
            } else if (reserva.isPago() && reserva.getPagamentoSaldoExternoId() != null
                    && reserva.saldoRestante().signum() > 0) {
                if (pixJaPago(reserva, reserva.getPagamentoSaldoExternoId(),
                        reserva.saldoRestante())) {
                    confirmarSaldoPix(reserva);
                    pago = true;
                }
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", reserva.getId());
            out.put("status", reserva.getStatus().name());
            out.put("pago", pago || reserva.isPago());
            out.put("saldoRestante", reserva.saldoRestante());
            out.put("pixExpiraEm", reserva.getPixExpiraEm() == null ? "" : reserva.getPixExpiraEm().toString());
            return out;
    
        } finally {
            destravar();
        }
    }

    /**
     * Webhook do Asaas: confirma pelo id da cobrança conferindo status e
     * VALOR no provedor. Se a cobrança não estiver ligada a nenhuma
     * reserva (criada mas o banco deu rollback), reconcilia pelo
     * externalReference. Devolve true quando achou a reserva.
     */
    public boolean confirmarPagamentoAsaas(String pagamentoExternoId) {
        travar();
        try {
            if (pagamentoExternoId == null || pagamentoExternoId.isBlank()) return false;
            var externo = pagamento.consultarPagamento(pagamentoExternoId);
            boolean pago = "RECEIVED".equals(externo.status()) || "CONFIRMED".equals(externo.status());
            if (!pago && "DESCONHECIDO".equals(externo.status())) {
                // Provedor sem consulta completa: cai para o status simples.
                String st = pagamento.consultarStatusPagamento(pagamentoExternoId);
                pago = "RECEIVED".equals(st) || "CONFIRMED".equals(st);
                if (!pago && "DEMO".equals(pagamento.nome())) {
                    // Demonstração: o evento já veio autenticado pelo token
                    // do webhook; não há provedor real para consultar.
                    pago = true;
                }
            }
            Optional<Reserva> porPrincipal = reservasRepo.findByPagamentoExternoId(pagamentoExternoId);
            if (porPrincipal.isPresent()) {
                Reserva r = porPrincipal.get();
                if (!pago) return true;
                if (r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                        || r.getStatus() == Reserva.Status.TRAVADA
                        || r.getStatus() == Reserva.Status.CHECKIN_BLOQUEADO) {
                    if (valorConfere(externo.valor(), r.totalAPagar())) {
                        liberarPagamento(r, "PIX (Asaas)");
                    } else {
                        alertarValorDivergente(r, r.totalAPagar(), externo.valor());
                    }
                } else if (r.getStatus() == Reserva.Status.CANCELADA
                        || r.getStatus() == Reserva.Status.CONCLUIDA
                        || r.getStatus() == Reserva.Status.NO_SHOW) {
                    alertasRepo.save(new Alerta("recepcao",
                            "PIX recebido para reserva " + r.getStatus() + " (" + r.getId()
                                    + ", " + brl(externo.valor())
                                    + "). Não confirmado — verificar reembolso.", agora()));
                    registrarAuditoria("sistema", "Sistema", "WEBHOOK_RESERVA_TERMINAL",
                            "reserva:" + r.getId(), "", brl(externo.valor()),
                            "Webhook Asaas para reserva terminal; não confirmado.");
                }
                return true;
            }
            Optional<Reserva> porDiferenca = reservasRepo.findByPixDiferencaExternoId(pagamentoExternoId);
            if (porDiferenca.isPresent()) {
                Reserva r = porDiferenca.get();
                if (pago && r.getDiferencaPendente() != null
                        && r.getDiferencaPendente().signum() > 0) {
                    if (valorConfere(externo.valor(), r.getDiferencaPendente())) {
                        limparPixDiferenca(r);
                        quitarDiferenca(r, "PIX (Asaas)");
                    } else {
                        alertarValorDivergente(r, r.getDiferencaPendente(), externo.valor());
                    }
                }
                return true;
            }
            Optional<Reserva> porSaldo = reservasRepo.findByPagamentoSaldoExternoId(pagamentoExternoId);
            if (porSaldo.isPresent()) {
                Reserva r = porSaldo.get();
                if (pago && r.saldoRestante().signum() > 0) {
                    if (valorConfere(externo.valor(), r.saldoRestante())) {
                        confirmarSaldoPix(r);
                    } else {
                        alertarValorDivergente(r, r.saldoRestante(), externo.valor());
                    }
                }
                return true;
            }
            // Reconciliação: cobrança paga sem reserva ligada (rollback depois
            // de criar a cobrança). O externalReference é o id da reserva.
            if (pago && externo.externalReference() != null) {
                Optional<Reserva> r = reservasRepo.findById(externo.externalReference());
                if (r.isPresent()) {
                    confirmarPagamentoExterno(r.get().getId(), pagamentoExternoId,
                            externo.valor(), "PIX (Asaas)");
                    return true;
                }
            }
            return false;
    
        } finally {
            destravar();
        }
    }

    /** Confirma o PIX do saldo: soma ao valor pago, sem nova chave. */
    private void confirmarSaldoPix(Reserva reserva) {
        BigDecimal saldo = reserva.saldoRestante();
        if (saldo.signum() <= 0) return;
        reserva.setValorPago((reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago())
                .add(saldo));
        reserva.setPagoCom(cortar((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ")
                + "PIX (" + pagamento.nome() + ")", 1000));
        reserva.setPixCopiaCola(null);
        reserva.setPixQrCodeImagem(null);
        reserva.setPixExpiraEm(null);
        reserva.setTravaExpiraEm(null); // paga: sem relógio de expiração (§69)
        reserva.setPagamentoSaldoExternoId(null);
        reservasRepo.save(reserva);
        registrarAuditoria(reserva.getContaEmail(), "Hóspede", "PAGAMENTO_SALDO",
                "reserva:" + reserva.getId(), "", brl(saldo), "Saldo pago via PIX.");
        if (reserva.getContaEmail() != null) {
            notificar(reserva.getContaEmail(), "Saldo pago",
                    "O saldo de " + brl(saldo) + " da reserva do quarto "
                            + reserva.getQuartoNumero() + " foi pago via PIX.", "estadia");
        }
    }

    /** Dados do pagador para o provedor real (com o id do cliente Asaas já guardado, quando há). */
    private PaymentProvider.Pagador pagadorDe(Reserva reserva, String remoteIp) {
        String clienteExternoId = null;
        if (reserva.getContaEmail() != null) {
            clienteExternoId = contasRepo.findById(reserva.getContaEmail())
                    .map(Conta::getAsaasCustomerId).orElse(null);
        }
        return new PaymentProvider.Pagador(
                reserva.getHospedeNome(), reserva.getDocumento(), reserva.getDocumentoTipo(),
                reserva.getContaEmail(), reserva.getTelefone(), clienteExternoId, remoteIp);
    }

    /** Guarda o id do cliente Asaas na conta, para reutilizar nos próximos pagamentos. */
    private void guardarClienteExterno(Reserva reserva, PaymentProvider.PaymentResult resultado) {
        if (resultado == null || resultado.clienteExternoId() == null
                || resultado.clienteExternoId().isBlank() || reserva.getContaEmail() == null) return;
        contasRepo.findById(reserva.getContaEmail()).ifPresent(conta -> {
            if (!resultado.clienteExternoId().equals(conta.getAsaasCustomerId())) {
                conta.setAsaasCustomerId(resultado.clienteExternoId());
                contasRepo.save(conta);
            }
        });
    }

    /**
     * Cancela no provedor SÓ as cobranças ainda pendentes (best-effort).
     * Cobrança já paga NÃO é cancelada aqui — quem trata é o reembolso.
     */
    private void cancelarPagamentoExternoSeHouver(Reserva reserva) {
        for (String externoId : new String[]{reserva.getPagamentoExternoId(),
                reserva.getPixDiferencaExternoId(), reserva.getPagamentoSaldoExternoId()}) {
            if (externoId == null || externoId.isBlank()) continue;
            try {
                String st = pagamento.consultarStatusPagamento(externoId);
                if ("RECEIVED".equals(st) || "CONFIRMED".equals(st)) continue;
                pagamento.cancelarPagamento(externoId);
            } catch (RuntimeException ignored) {
                // Best-effort: o cancelamento da reserva não pode falhar por isso.
            }
        }
    }

    /** Mensagem de cartão inválido (no modo demo, lembra o cartão de teste). */
    private String erroCartaoInvalido() {
        return "DEMO".equals(pagamento.nome())
                ? "Número do cartão de teste inválido. Use 4111 1111 1111 1111."
                : "Número do cartão inválido — confira os dígitos.";
    }

    private void liberarPagamento(Reserva reserva, String meio) {
        if (reserva.getStatus() == Reserva.Status.PAGA
                || reserva.getStatus() == Reserva.Status.CONCLUIDA) {
            return; // idempotente: já liberado, não cobra/debita/gera chave de novo
        }
        reserva.setStatus(Reserva.Status.PAGA);
        reserva.setPagoCom(cortar(meio, 1000));
        reserva.setMotivoBloqueio(null);
        reserva.setValorPago(reserva.totalAPagar());
        reserva.setPixCopiaCola(null);
        reserva.setPixQrCodeImagem(null);
        reserva.setPixExpiraEm(null);
        reserva.setTravaExpiraEm(null); // paga: sem relógio de expiração (§69)
        // Chave digital: 12 hex (era 6) e expira no check-out às 14h.
        reserva.setChaveDigital("IP-" + reserva.getQuartoNumero() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase());
        reserva.setChaveLiberada(false);
        reserva.setChaveExpiraEm(reserva.getCheckout().atTime(14, 0).atZone(ZONA).toInstant());
        // Uso do cupom: contabilizado UMA vez, no pagamento.
        contabilizarUsoCupom(reserva);
        // Pontos do desconto debitados UMA vez.
        if (reserva.getPontosUsados() > 0 && !reserva.isPontosDebitados()
                && reserva.getContaEmail() != null) {
            contasRepo.findById(reserva.getContaEmail()).ifPresent(conta -> {
                conta.setPontos(Math.max(0, conta.getPontos() - reserva.getPontosUsados()));
                contasRepo.save(conta);
            });
            reserva.setPontosDebitados(true);
        }
        reservasRepo.save(reserva);
        criarTarefasAdicionais(reserva);
        registrarAuditoria(reserva.getContaEmail(), "Hóspede", "PAGAMENTO",
                "reserva:" + reserva.getId(), "", brl(reserva.getValorPago()),
                "Pagamento confirmado via " + meio + ".");
        if (reserva.getContaEmail() != null) {
            notificar(reserva.getContaEmail(), "Pagamento confirmado",
                    "Sua reserva do quarto " + reserva.getQuartoNumero() + " foi confirmada. Faça o check-in online para liberar a chave digital às 11h do dia da chegada.",
                    "estadia");
        }
    }

    /**
     * Tarefas dos adicionais (história 2): quando a reserva é PAGA, cada
     * adicional vira um alerta para o cargo responsável, VINCULADO à
     * reserva (quarto, hóspede, datas, item e valor). Spa → painel do Spa
     * ("spa"); transfer e café → painel do Concierge ("concierge").
     */
    private void criarTarefasAdicionais(Reserva reserva) {
        String base = "Quarto " + reserva.getQuartoNumero() + " (" + reserva.getHospedeNome() + "), "
                + reserva.getCheckin() + " → " + reserva.getCheckout()
                + " · Reserva " + reserva.getId() + ".";
        if (reserva.isAdicionalSpa()) {
            Alerta a = new Alerta("spa",
                    "Massagem / sessão de spa (50 min) — " + base + " R$ 150,00.", agora());
            a.setReservaId(reserva.getId());
            alertasRepo.save(a);
        }
        if (reserva.isAdicionalTransfer()) {
            Alerta a = new Alerta("concierge",
                    "Transfer aeroporto ↔ hotel (ida e volta) — " + base + " R$ 180,00.", agora());
            a.setReservaId(reserva.getId());
            alertasRepo.save(a);
        }
        if (reserva.isAdicionalCafe()) {
            BigDecimal valorCafe = Reserva.PRECO_ADICIONAL_CAFE
                    .multiply(BigDecimal.valueOf(reserva.getHospedes()))
                    .multiply(BigDecimal.valueOf(reserva.diarias()))
                    .setScale(2, RoundingMode.HALF_UP);
            Alerta a = new Alerta("concierge",
                    "Café da manhã no quarto × " + reserva.getHospedes()
                            + (reserva.getHospedes() == 1 ? " pessoa × " : " pessoas × ")
                            + reserva.diarias()
                            + (reserva.diarias() == 1 ? " noite — " : " noites — ")
                            + base + " " + brl(valorCafe) + " (R$ 45,00 por pessoa, por diária).", agora());
            a.setReservaId(reserva.getId());
            alertasRepo.save(a);
        }
    }

    /** Cancelou a reserva: as tarefas dos adicionais somem do painel. */
    private void removerTarefasAdicionais(String reservaId) {
        List<Alerta> tarefas = alertasRepo.findAll().stream()
                .filter(a -> reservaId.equals(a.getReservaId()))
                .toList();
        alertasRepo.deleteAll(tarefas);
    }

    // ---- check-in online / chave digital --------------------------------

    public record CheckinResult(Reserva reserva, long pontosGanhos, String mensagem, BigDecimal saldoRestante) {}

    /**
     * Check-in online: valida CPF (dígitos verificadores) ou passaporte,
     * guarda acompanhantes e pedidos especiais e credita os pontos do Clube
     * Imperial na hora, sobre o valor pago da estadia. A chave digital só é
     * liberada para quem fez o check-in — e só abre às 11h do dia da chegada.
     * Trava de data: o check-in só abre no dia da chegada (antes disso, a
     * mensagem mostra a data). Se houver saldo restante (consumos/pedidos
     * lançados antes do check-in), a mensagem avisa o valor para quitar.
     */
    public CheckinResult checkinOnline(String id, String nomeCompleto, String documento,
                                       String documentoTipo, LocalDate dataNascimento,
                                       String telefone, String endereco, List<String> acompanhantes,
                                       String horaChegadaPrevista, String pedidosEspeciais,
                                       boolean aceitouTermos) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Check-in online só depois do pagamento confirmado.");
            }
            if (!hoje().isBefore(reserva.getCheckout())) {
                throw new IllegalStateException("A estadia já terminou — check-in não é mais possível.");
            }
            if (hoje().isBefore(reserva.getCheckin())) {
                throw new IllegalStateException("O check-in só abre no dia da chegada ("
                        + dataBr(reserva.getCheckin()) + "). Sua chegada é "
                        + dataBr(reserva.getCheckin()) + " — volte nesse dia.");
            }
            if (reserva.isCheckinFeito()) {
                throw new IllegalStateException("O check-in online desta reserva já foi feito.");
            }
            if (!aceitouTermos) {
                throw new IllegalArgumentException("É preciso aceitar os termos da estadia para fazer o check-in online.");
            }
            if (nomeCompleto == null || nomeCompleto.isBlank() || nomeCompleto.trim().length() > 120) {
                throw new IllegalArgumentException("Informe o nome completo (até 120 caracteres).");
            }
            if ((telefone != null && telefone.length() > 30)
                    || (endereco != null && endereco.length() > 300)
                    || (horaChegadaPrevista != null && horaChegadaPrevista.length() > 20)
                    || (pedidosEspeciais != null && pedidosEspeciais.length() > 1000)) {
                throw new IllegalArgumentException("Algum campo do check-in está longo demais.");
            }
            if (acompanhantes != null && (acompanhantes.size() > 10
                    || acompanhantes.stream().anyMatch(a -> a == null || a.length() > 120))) {
                throw new IllegalArgumentException("Acompanhantes inválidos (máximo 10, nome até 120 caracteres).");
            }
            if (acompanhantes != null && acompanhantes.size() + 1 > reserva.getHospedes()) {
                throw new IllegalArgumentException("A reserva é para " + reserva.getHospedes()
                        + " hóspede(s) — acompanhantes acima da quantidade reservada.");
            }
            com.imperialpalace.auth.AuthService.validarMaioridade(dataNascimento);
            if (!CpfValidator.documentoValido(documento, documentoTipo)) {
                if ("PASSAPORTE".equalsIgnoreCase(documentoTipo)) {
                    throw new IllegalArgumentException("Passaporte inválido — informe de 6 a 20 caracteres alfanuméricos.");
                }
                throw new IllegalArgumentException("CPF inválido — confira os 11 dígitos (ex.: 529.982.247-25).");
            }
            // Documento de outra pessoa: se a conta já tem documento, o
            // check-in tem que ser com o mesmo (não troca a identidade).
            if (reserva.getContaEmail() != null) {
                contasRepo.findById(reserva.getContaEmail()).ifPresent(conta -> {
                    if (conta.getDocumento() != null && !conta.getDocumento().isBlank()
                            && !conta.getDocumento().replaceAll("[^0-9A-Za-z]", "")
                                    .equalsIgnoreCase(documento.replaceAll("[^0-9A-Za-z]", ""))) {
                        throw new IllegalArgumentException(
                                "O documento não bate com o da conta. Use o documento do titular.");
                    }
                });
            }
            reserva.setHospedeNome(nomeCompleto.trim());
            reserva.setDocumento(documento.replaceAll("\\s+", ""));
            reserva.setDocumentoTipo("PASSAPORTE".equalsIgnoreCase(documentoTipo) ? "PASSAPORTE" : "CPF");
            reserva.setTelefone(telefone);
            reserva.setEndereco(endereco);
            try {
                reserva.setAcompanhantesJson(acompanhantes == null ? "[]"
                        : JSON.writeValueAsString(acompanhantes));
            } catch (JsonProcessingException e) {
                reserva.setAcompanhantesJson("[]");
            }
            reserva.setHoraChegadaPrevista(horaChegadaPrevista);
            reserva.setPedidosEspeciais(pedidosEspeciais);
            reserva.setCheckinFeito(true);
            reserva.setCheckinFeitoEm(agora());

            long pontosGanhos = 0;
            if (reserva.getContaEmail() != null) {
                Optional<Conta> contaOpt = contasRepo.findById(reserva.getContaEmail());
                if (contaOpt.isPresent()) {
                    Conta conta = contaOpt.get();
                    if (dataNascimento != null && conta.getDataNascimento() == null) {
                        conta.setDataNascimento(dataNascimento);
                    }
                    BigDecimal mult = ClubeImperial.multiplicadorEfetivo(
                            conta.getPontosVitalicios(), conta.getDataNascimento(), hoje());
                    // Base do Clube = valor pago NESTE momento; o complemento
                    // do check-out é sobre o que passar disso (consumo etc.).
                    BigDecimal base = reserva.getValorPago() == null
                            ? BigDecimal.ZERO : reserva.getValorPago();
                    reserva.setValorBasePontosCreditada(base);
                    pontosGanhos = ClubeImperial.pontosPorValor(base, mult);
                    conta.setPontos(conta.getPontos() + pontosGanhos);
                    conta.setPontosVitalicios(conta.getPontosVitalicios() + pontosGanhos);
                    contasRepo.save(conta);
                    reserva.setPontosCreditadosBase(pontosGanhos);
                }
            }
            reservasRepo.save(reserva);
            alertasRepo.save(new Alerta("recepcao",
                    "Check-in online feito — quarto " + reserva.getQuartoNumero() + " (" + reserva.getHospedeNome()
                            + "), chegada " + reserva.getCheckin() + " às " + (horaChegadaPrevista == null ? "11h" : horaChegadaPrevista) + ".",
                    agora()));
            notificar("gerente.recepcao@imperialpalace.com", "Check-in online feito",
                    "O hóspede " + reserva.getHospedeNome() + " fez o check-in online do quarto "
                            + reserva.getQuartoNumero() + ".", "checkin");
            String mensagem = pontosGanhos > 0
                    ? "Check-in feito! Você ganhou " + pontosGanhos + " pontos do Clube Imperial."
                    : "Check-in feito! A chave digital será liberada às 11h do dia da chegada.";
            // Saldo pendente no check-in (consumos/pedidos lançados antes dele):
            // avisa o valor na mensagem, em vez de deixar passar em silêncio.
            BigDecimal saldo = reserva.saldoRestante();
            if (saldo.signum() > 0) {
                mensagem += " Atenção: ainda há um saldo de " + brl(saldo)
                        + " pendente (consumos/pedidos) — quite agora no app ou pague no check-out.";
            }
            return new CheckinResult(reserva, pontosGanhos, mensagem, saldo);
    
        } finally {
            destravar();
        }
    }

    /** Data no formato dd/MM/aaaa para as mensagens (ex.: 04/12/2026). */
    private static String dataBr(LocalDate data) {
        return String.format("%02d/%02d/%04d", data.getDayOfMonth(), data.getMonthValue(), data.getYear());
    }

    /**
     * Libera a chave digital para abrir a porta. Só funciona com pagamento
     * confirmado + check-in online feito + dia da chegada + a partir das 11h.
     */
    public Reserva liberarChave(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("A chave digital só é liberada após a confirmação do pagamento.");
            }
            if (!hoje().isBefore(reserva.getCheckout())
                    || (reserva.getChaveExpiraEm() != null && agora().isAfter(reserva.getChaveExpiraEm()))) {
                throw new IllegalStateException("A estadia já terminou — a chave não abre mais.");
            }
            if (reserva.getChaveDigital() == null) {
                throw new IllegalStateException("Esta reserva não tem chave digital ativa.");
            }
            if (!reserva.isCheckinFeito()) {
                throw new IllegalStateException("Faça o check-in online primeiro — a chave só é liberada para quem fez o check-in.");
            }
            LocalDate dia = hoje();
            if (dia.isBefore(reserva.getCheckin())) {
                throw new IllegalStateException("A chave só abre no dia da chegada (" + reserva.getCheckin() + "), às 11h.");
            }
            if (dia.equals(reserva.getCheckin())
                    && agoraLocal().toLocalTime().isBefore(HORA_LIBERACAO_CHAVE)) {
                throw new IllegalStateException("A chave será liberada às 11h de hoje (" + reserva.getCheckin() + ").");
            }
            reserva.setChaveLiberada(true);
            reserva.setChaveLiberadaEm(agora());
            reservasRepo.save(reserva);
            if (reserva.getContaEmail() != null) {
                notificar(reserva.getContaEmail(), "Chave digital liberada",
                        "Sua chave digital do quarto " + reserva.getQuartoNumero() + " está liberada: "
                                + reserva.getChaveDigital(), "chave");
            }
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Check-in na recepção: valida o pagamento e a data, e marca a
     *  reserva como hospedada (check-in de recepção). Trava de data igual
     *  à do check-in online: antes do dia da chegada, a recepção também
     *  não consegue fazer o check-in. Não credita pontos do Clube
     *  Imperial nem libera a chave — isso continua sendo do check-in
     *  online, que o hóspede ainda pode fazer depois (a chave só abre
     *  com o check-in online feito). */
    public Reserva checkin(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Check-in bloqueado: "
                        + (reserva.getMotivoBloqueio() != null ? reserva.getMotivoBloqueio()
                        : "pagamento ainda não confirmado. Regularize pelo app ou na recepção."));
            }
            if (hoje().isBefore(reserva.getCheckin())) {
                throw new IllegalStateException("O check-in só abre no dia da chegada ("
                        + dataBr(reserva.getCheckin()) + "). A chegada desta reserva é "
                        + dataBr(reserva.getCheckin()) + ".");
            }
            if (!hoje().isBefore(reserva.getCheckout())) {
                throw new IllegalStateException("A estadia já terminou — check-in não é mais possível.");
            }
            if (!reserva.isCheckinRecepcaoFeito()) {
                reserva.setCheckinRecepcaoFeito(true);
                reservasRepo.save(reserva);
                alertasRepo.save(new Alerta("recepcao",
                        "Check-in de recepção feito — quarto " + reserva.getQuartoNumero()
                                + " (" + reserva.getHospedeNome() + ").",
                        agora()));
            }
            return reserva;
    
        } finally {
            destravar();
        }
    }

    // ---- check-out digital ----------------------------------------------

    /** Check-out exige reserva PAGA, check-in feito e estadia começada. */
    private void exigirCheckoutPossivel(Reserva reserva) {
        if (reserva.getStatus() != Reserva.Status.PAGA) {
            throw new IllegalStateException("Check-out só pode ser feito após o pagamento da reserva.");
        }
        if (reserva.isCheckoutFeito()) {
            throw new IllegalStateException("O check-out desta reserva já foi feito.");
        }
        if (!reserva.isCheckinFeito() && !reserva.isCheckinRecepcaoFeito()) {
            throw new IllegalStateException("O check-in ainda não foi feito — não há check-out a fazer.");
        }
        if (hoje().isBefore(reserva.getCheckin())) {
            throw new IllegalStateException("A estadia ainda não começou — check-out só a partir de "
                    + dataBr(reserva.getCheckin()) + ".");
        }
    }

    /** Late check-out: 50% da diária como consumo, uma única vez. */
    private void lancarLateCheckoutSePreciso(Reserva reserva) {
        boolean jaLancado = reserva.getConsumos().stream()
                .anyMatch(c -> "Late check-out (50% da diária)".equals(c.getDescricao()));
        if (jaLancado) return;
        BigDecimal valor = (reserva.getDiaria() == null ? BigDecimal.ZERO : reserva.getDiaria())
                .multiply(new BigDecimal("0.50")).setScale(2, RoundingMode.HALF_UP);
        Consumo c = new Consumo("Late check-out (50% da diária)", valor, agora());
        c.setSetor("Recepção");
        reserva.getConsumos().add(c);
        reservasRepo.save(reserva);
    }

    /**
     * Pontos complemento do check-out: sobre (total geral − base já
     * creditada no check-in), uma única vez. Sem check-in online a base
     * é zero e o total inteiro pontua aqui.
     */
    private long creditarPontosComplemento(Reserva reserva) {
        if (reserva.isPontosComplementoCreditado() || reserva.getContaEmail() == null) return 0;
        Optional<Conta> contaOpt = contasRepo.findById(reserva.getContaEmail());
        if (contaOpt.isEmpty()) return 0;
        Conta conta = contaOpt.get();
        BigDecimal mult = ClubeImperial.multiplicadorEfetivo(
                conta.getPontosVitalicios(), conta.getDataNascimento(), hoje());
        BigDecimal base = reserva.getValorBasePontosCreditada() == null
                ? BigDecimal.ZERO : reserva.getValorBasePontosCreditada();
        BigDecimal restante = reserva.totalGeral().subtract(base).max(BigDecimal.ZERO);
        long pontos = ClubeImperial.pontosPorValor(restante, mult);
        if (pontos > 0) {
            conta.setPontos(conta.getPontos() + pontos);
            conta.setPontosVitalicios(conta.getPontosVitalicios() + pontos);
            contasRepo.save(conta);
            reserva.setPontosCreditadosConsumo(
                    reserva.getPontosCreditadosConsumo() + pontos);
        }
        reserva.setPontosComplementoCreditado(true);
        return pontos;
    }

    /** Recibo único no formato REC-<n>-<ano> (não duplica em concorrência). */
    private String proximoRecibo() {
        long n = reservasRepo.countByStatus(Reserva.Status.CONCLUIDA) + 1;
        String recibo = "REC-" + n + "-" + hoje().getYear();
        while (reservasRepo.existsByReciboNumero(recibo)) {
            n++;
            recibo = "REC-" + n + "-" + hoje().getYear();
        }
        return recibo;
    }

    public record CheckoutResult(Reserva reserva, String recibo, BigDecimal saldoPago,
                                 long pontosComplemento, boolean aguardandoPix) {}

    /**
     * Check-out digital: revisa o extrato, paga só o saldo restante
     * (cartão ou PIX), gera recibo, aceita late check-out e avaliação. Ao
     * fechar: quarto liberado, chave desativada, pontos do consumo
     * creditados como complemento e alertas para governança, mensageiro e
     * recepção. No PIX real (Asaas), o saldo fica pendente e o check-out
     * NÃO conclui — devolve aguardandoPix=true e o front faz polling até
     * confirmar (o cliente então chama o check-out de novo).
     */
    public CheckoutResult checkoutDigital(String id, String meioPagamento, String numeroCartao,
                                          Long cartaoSalvoId, boolean lateCheckout,
                                          Integer avaliacaoNota, String avaliacaoComentario) {
        travar();
        try {
            return checkoutDigital(id, meioPagamento, numeroCartao, cartaoSalvoId, lateCheckout,
                    avaliacaoNota, avaliacaoComentario, null, null, null, null);
    
        } finally {
            destravar();
        }
    }

    /** Check-out digital, com os dados completos do cartão (Asaas tokeniza no servidor). */
    public CheckoutResult checkoutDigital(String id, String meioPagamento, String numeroCartao,
                                          Long cartaoSalvoId, boolean lateCheckout,
                                          Integer avaliacaoNota, String avaliacaoComentario,
                                          String nomeTitular, String validade, String cvv, String remoteIp) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirCheckoutPossivel(reserva);
            if (avaliacaoNota != null && (avaliacaoNota < 1 || avaliacaoNota > 5)) {
                throw new IllegalArgumentException("A avaliação vai de 1 a 5.");
            }
            if (avaliacaoComentario != null && avaliacaoComentario.length() > 500) {
                throw new IllegalArgumentException("Comentário da avaliação longo demais (até 500 caracteres).");
            }
            validarDadosCartao(nomeTitular, validade, cvv);
            if (lateCheckout) {
                lancarLateCheckoutSePreciso(reserva);
            }
            BigDecimal saldo = reserva.saldoRestante();
            if (saldo.signum() > 0) {
                pagarSaldoRestante(reserva, meioPagamento, numeroCartao, cartaoSalvoId,
                        nomeTitular, validade, cvv, remoteIp);
                if (reserva.getPagamentoSaldoExternoId() != null
                        && reserva.saldoRestante().signum() > 0) {
                    // PIX real: o saldo ficou pendente — o check-out só conclui
                    // depois que o pagamento for confirmado (polling/webhook).
                    reservasRepo.save(reserva);
                    return new CheckoutResult(reserva, null, BigDecimal.ZERO, 0, true);
                }
            }
            // Complemento de pontos: só o que ainda não foi creditado (consumo + extensão).
            // A base já creditada no check-in foi o valorPago da época do pagamento;
            // o complemento é sobre (total geral − base já creditada).
            long pontosComplemento = creditarPontosComplemento(reserva);
            reserva.setReciboNumero(proximoRecibo());
            reserva.setLateCheckout(lateCheckout);
            reserva.setAvaliacaoNota(avaliacaoNota);
            reserva.setAvaliacaoComentario(avaliacaoComentario);
            reserva.setCheckoutFeito(true);
            revogarChave(reserva);
            reserva.setStatus(Reserva.Status.CONCLUIDA);
            reservasRepo.save(reserva);

            alertasRepo.save(new Alerta("camareira",
                    "O quarto " + reserva.getQuartoNumero() + " foi pago e está vazio, pode ir limpar!",
                    agora()));
            alertasRepo.save(new Alerta("mensageiro",
                    "Check-out do quarto " + reserva.getQuartoNumero() + " — recolher as malas se o hóspede pedir.",
                    agora()));
            alertasRepo.save(new Alerta("recepcao",
                    "Check-out digital concluído — quarto " + reserva.getQuartoNumero()
                            + " (" + reserva.getHospedeNome() + "). Recibo " + reserva.getReciboNumero() + ".",
                    agora()));
            // Ciclo de limpeza: o quarto entra em "Aguardando Limpeza" e só
            // volta a "Disponível" quando a Governança marcar a limpeza feita.
            marcarEmLimpeza(reserva);
            if (reserva.getContaEmail() != null) {
                notificar(reserva.getContaEmail(), "Check-out concluído",
                        "Obrigado pela estadia! Recibo " + reserva.getReciboNumero()
                                + (pontosComplemento > 0 ? " Você ganhou mais " + pontosComplemento + " pontos do Clube Imperial." : ""),
                        "checkout");
            }
            return new CheckoutResult(reserva, reserva.getReciboNumero(), saldo, pontosComplemento, false);
    
        } finally {
            destravar();
        }
    }

    /** Check-out simples (compatibilidade): avisa a camareira. O check-out
     *  SÓ conclui com o saldo zerado (lote 2, história 1): com saldo
     *  pendente, bloqueia com o valor — quite antes ("Pagar agora"). */
    public Reserva checkout(String id) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            exigirCheckoutPossivel(reserva);
            BigDecimal saldo = reserva.saldoRestante();
            if (saldo.signum() > 0) {
                throw new IllegalStateException("Check-out bloqueado: saldo pendente de " + brl(saldo)
                        + " — quite o saldo antes de concluir.");
            }
            creditarPontosComplemento(reserva);
            if (reserva.getReciboNumero() == null) {
                reserva.setReciboNumero(proximoRecibo());
            }
            reserva.setStatus(Reserva.Status.CONCLUIDA);
            reserva.setCheckoutFeito(true);
            revogarChave(reserva);
            reservasRepo.save(reserva);
            alertasRepo.save(new Alerta("camareira",
                    "O quarto " + reserva.getQuartoNumero() + " foi pago e está vazio, pode ir limpar!",
                    agora()));
            marcarEmLimpeza(reserva);
            return reserva;
    
        } finally {
            destravar();
        }
    }

    // ---- ciclo de limpeza -------------------------------------------------

    /**
     * Check-out concluído: o quarto entra em "Aguardando Limpeza".
     * Fica bloqueado para novas reservas imediatas (check-in hoje) e
     * aparece como pendente no painel da Governança. Reservas futuras
     * do mesmo quarto continuam valendo — a limpeza é feita no mesmo dia.
     */
    private void marcarEmLimpeza(Reserva reserva) {
        quarto(reserva.getQuartoNumero()).ifPresent(q -> {
            q.setEmLimpeza(true);
            q.setLimpezaDesde(agora());
            q.setLimpezaReservaId(reserva.getId());
            q.setLimpezaMarcadaPor(null);
            q.setLimpezaConcluidaEm(null);
            quartosRepo.save(q);
        });
        alertasRepo.save(new Alerta("governanca",
                "Quarto " + reserva.getQuartoNumero() + " aguardando limpeza — check-out da reserva "
                        + reserva.getId() + " (" + reserva.getHospedeNome() + "). Marque "
                        + "\"Limpeza concluída\" no painel quando terminar.",
                agora()));
    }

    /** Quartos aguardando limpeza, com a reserva que gerou a pendência. */
    public List<Map<String, Object>> listarLimpezasPendentes() {
        return listarQuartos().stream()
                .filter(Quarto::isEmLimpeza)
                .sorted(Comparator.comparing(q -> q.getLimpezaDesde() == null ? Instant.MIN : q.getLimpezaDesde()))
                .map(q -> {
                    Map<String, Object> linha = new LinkedHashMap<>();
                    linha.put("quarto", q.getNumero());
                    linha.put("tipo", q.getTipo());
                    linha.put("nome", q.getNome());
                    linha.put("desde", q.getLimpezaDesde() == null ? "" : q.getLimpezaDesde().toString());
                    linha.put("reservaId", q.getLimpezaReservaId() == null ? "" : q.getLimpezaReservaId());
                    String hospede = "";
                    String checkin = "";
                    String checkout = "";
                    if (q.getLimpezaReservaId() != null) {
                        Reserva r = reservasRepo.findById(q.getLimpezaReservaId()).orElse(null);
                        if (r != null) {
                            hospede = r.getHospedeNome();
                            checkin = r.getCheckin().toString();
                            checkout = r.getCheckout().toString();
                        }
                    }
                    linha.put("hospede", hospede);
                    linha.put("checkin", checkin);
                    linha.put("checkout", checkout);
                    return linha;
                }).toList();
    }

    /**
     * "Limpeza concluída" — só a Governança (Governanta, Camareira,
     * Auxiliar de Limpeza, Encarregado de Lavanderia). Só então o quarto
     * volta a "Disponível" para novas reservas. Registra quem marcou e
     * quando, e avisa a Recepção.
     */
    public Map<String, Object> concluirLimpeza(int numero, String cargo, String usuario) {
        if (!com.imperialpalace.auth.AuthService.podeMarcarLimpeza(cargo)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Só a Governança pode marcar a limpeza como concluída.");
        }
        Quarto q = quartosRepo.findById(numero)
                .orElseThrow(() -> new IllegalArgumentException("Quarto " + numero + " não existe."));
        if (!q.isEmLimpeza()) {
            throw new IllegalStateException("O quarto " + numero + " não está aguardando limpeza.");
        }
        q.setEmLimpeza(false);
        q.setLimpezaMarcadaPor(cargo + " (" + usuario + ")");
        q.setLimpezaConcluidaEm(agora());
        quartosRepo.save(q);
        String marcadoPor = q.getLimpezaMarcadaPor();
        alertasRepo.save(new Alerta("recepcao",
                "Limpeza do quarto " + numero + " concluída por " + marcadoPor
                        + " — quarto disponível para novas reservas.",
                agora()));
        notificar("gerente.recepcao@imperialpalace.com", "Limpeza concluída — quarto " + numero,
                "A limpeza do quarto " + numero + " foi concluída por " + marcadoPor
                        + ". O quarto está disponível para novas reservas.",
                "limpeza");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("quarto", numero);
        out.put("emLimpeza", false);
        out.put("limpezaMarcadaPor", marcadoPor);
        out.put("limpezaConcluidaEm", q.getLimpezaConcluidaEm().toString());
        registrarAuditoria(usuario, cargo, "LIMPEZA_CONCLUIDA", "quarto:" + numero,
                "Aguardando Limpeza", "Disponível",
                "Limpeza do quarto " + numero + " concluída por " + marcadoPor + ".");
        return out;
    }

    // ---- manutenção (história 2) ------------------------------------------

    /**
     * Coloca um quarto "Em Manutenção" — só Governança ou Recepção (e a
     * direção). O quarto some das buscas e não aceita novas reservas em
     * nenhum período; reservas futuras já feitas continuam valendo.
     * Não vale para quarto ocupado hoje.
     */
    public Map<String, Object> iniciarManutencao(int numero, String cargo, String setor,
                                                 String usuario, String motivo) {
        travar();
        try {
            return iniciarManutencao(numero, cargo, setor, usuario, motivo, null);
    
        } finally {
            destravar();
        }
    }

    public Map<String, Object> iniciarManutencao(int numero, String cargo, String setor,
                                                 String usuario, String motivo,
                                                 LocalDate manutencaoAte) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeGerenciarManutencao(cargo, setor)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só a Governança ou a Recepção podem colocar um quarto em manutenção.");
            }
            Quarto q = quartosRepo.findById(numero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + numero + " não existe."));
            if (q.isEmManutencao()) {
                throw new IllegalStateException("O quarto " + numero + " já está em manutenção.");
            }
            if (quartoOcupadoHoje(numero)) {
                throw new IllegalStateException("O quarto " + numero + " está ocupado hoje — não pode entrar em manutenção agora.");
            }
            if (motivo != null && motivo.length() > 500) {
                throw new IllegalArgumentException("Motivo da manutenção longo demais (até 500 caracteres).");
            }
            // Previsão de liberação: padrão 7 dias. Só bloqueia check-ins até
            // essa data — reserva depois da previsão continua vendável.
            LocalDate ate = manutencaoAte == null ? hoje().plusDays(7) : manutencaoAte;
            if (ate.isBefore(hoje()) || ate.isAfter(hoje().plusDays(365))) {
                throw new IllegalArgumentException("A previsão de liberação vai de hoje até 1 ano.");
            }
            q.setEmManutencao(true);
            q.setManutencaoMotivo(motivo == null ? "" : motivo.trim());
            q.setManutencaoDesde(agora());
            q.setManutencaoPor(cargo + " (" + usuario + ")");
            q.setManutencaoAte(ate);
            q.setManutencaoEncerradaEm(null);
            quartosRepo.save(q);
            long futurasAfetadas = reservasRepo
                    .findByQuartoNumeroAndStatusInAndCheckoutAfterOrderByCheckinAsc(
                            numero, STATUS_BLOQUEANTES, hoje()).stream()
                    .filter(r -> !r.getCheckin().isAfter(ate)).count();
            if (futurasAfetadas > 0) {
                alertasRepo.save(new Alerta("recepcao",
                        "Atenção: o quarto " + numero + " entrou em manutenção até " + ate
                                + " e tem " + futurasAfetadas
                                + " reserva(s) futura(s) nesse período — realocar os hóspedes.",
                        agora()));
            }
            alertasRepo.save(new Alerta("governanca",
                    "Quarto " + numero + " em manutenção"
                            + (q.getManutencaoMotivo().isBlank() ? "." : " — " + q.getManutencaoMotivo() + ".")
                            + " Não aparece como disponível até o fim da manutenção.",
                    agora()));
            registrarAuditoria(usuario, cargo, "MANUTENCAO_INICIO", "quarto:" + numero,
                    "Disponível", "Em Manutenção",
                    "Quarto " + numero + " em manutenção"
                            + (q.getManutencaoMotivo().isBlank() ? "." : " — " + q.getManutencaoMotivo() + "."));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("quarto", numero);
            out.put("emManutencao", true);
            out.put("manutencaoMotivo", q.getManutencaoMotivo());
            out.put("manutencaoDesde", q.getManutencaoDesde().toString());
            out.put("manutencaoPor", q.getManutencaoPor());
            out.put("manutencaoAte", q.getManutencaoAte().toString());
            out.put("reservasFuturasAfetadas", futurasAfetadas);
            return out;
    
        } finally {
            destravar();
        }
    }

    /**
     * Encerra a manutenção — só Governança ou Recepção (e a direção).
     * O quarto NUNCA volta direto para "Disponível": transita para
     * "Aguardando Limpeza" e só a Governança libera com "Limpeza concluída".
     */
    public Map<String, Object> encerrarManutencao(int numero, String cargo, String setor, String usuario) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeGerenciarManutencao(cargo, setor)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Só a Governança ou a Recepção podem encerrar a manutenção de um quarto.");
            }
            Quarto q = quartosRepo.findById(numero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + numero + " não existe."));
            if (!q.isEmManutencao()) {
                throw new IllegalStateException("O quarto " + numero + " não está em manutenção.");
            }
            q.setEmManutencao(false);
            // Histórico preservado: motivo/desde/por ficam; só marca o fim.
            q.setManutencaoEncerradaEm(agora());
            q.setEmLimpeza(true);
            q.setLimpezaDesde(agora());
            q.setLimpezaReservaId(null);
            q.setLimpezaMarcadaPor(null);
            q.setLimpezaConcluidaEm(null);
            quartosRepo.save(q);
            alertasRepo.save(new Alerta("governanca",
                    "Manutenção do quarto " + numero + " encerrada por " + cargo + " (" + usuario + ")"
                            + " — quarto aguardando limpeza antes de voltar à venda.",
                    agora()));
            registrarAuditoria(usuario, cargo, "MANUTENCAO_FIM", "quarto:" + numero,
                    "Em Manutenção", "Aguardando Limpeza",
                    "Manutenção do quarto " + numero + " encerrada; quarto em conferência/limpeza.");
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("quarto", numero);
            out.put("emManutencao", false);
            out.put("emLimpeza", true);
            return out;
    
        } finally {
            destravar();
        }
    }

    /** Quartos em manutenção, com motivo, desde quando e quem bloqueou. */
    public List<Map<String, Object>> listarManutencoes() {
        return listarQuartos().stream()
                .filter(Quarto::isEmManutencao)
                .sorted(Comparator.comparing(q -> q.getManutencaoDesde() == null ? Instant.MIN : q.getManutencaoDesde()))
                .map(q -> {
                    Map<String, Object> linha = new LinkedHashMap<>();
                    linha.put("quarto", q.getNumero());
                    linha.put("tipo", q.getTipo());
                    linha.put("nome", q.getNome());
                    linha.put("motivo", q.getManutencaoMotivo() == null ? "" : q.getManutencaoMotivo());
                    linha.put("desde", q.getManutencaoDesde() == null ? "" : q.getManutencaoDesde().toString());
                    linha.put("por", q.getManutencaoPor() == null ? "" : q.getManutencaoPor());
                    linha.put("ate", q.getManutencaoAte() == null ? "" : q.getManutencaoAte().toString());
                    return linha;
                }).toList();
    }

    // ---- quitar o saldo restante (check-in ou check-out) -------------------

    /**
     * Paga o saldo restante de uma reserva PAGA (consumos/pedidos lançados
     * depois do pagamento): cartão ou PIX. No PIX de demonstração, o código
     * é gerado e confirmado na hora; no PIX real (Asaas), o código é gerado
     * e fica pendente — a confirmação vem pelo polling/webhook e o método
     * devolve ZERO (nada pago ainda). Devolve o saldo pago.
     */
    public BigDecimal pagarSaldoRestante(Reserva reserva, String meioPagamento,
                                         String numeroCartao, Long cartaoSalvoId) {
        return pagarSaldoRestante(reserva, meioPagamento, numeroCartao, cartaoSalvoId,
                null, null, null, null);
    }

    /** Paga o saldo restante, com os dados completos do cartão (Asaas tokeniza no servidor). */
    public BigDecimal pagarSaldoRestante(Reserva reserva, String meioPagamento,
                                         String numeroCartao, Long cartaoSalvoId,
                                         String nomeTitular, String validade, String cvv, String remoteIp) {
        if (reserva.getStatus() != Reserva.Status.PAGA) {
            throw new IllegalStateException("Só é possível quitar o saldo de uma reserva paga e ativa.");
        }
        validarDadosCartao(nomeTitular, validade, cvv);
        BigDecimal saldo = reserva.saldoRestante();
        if (saldo.signum() <= 0) {
            throw new IllegalStateException("Não há saldo pendente nesta reserva.");
        }
        if (!"PIX".equalsIgnoreCase(meioPagamento) && cartaoSalvoId == null
                && (numeroCartao == null || numeroCartao.replaceAll("\\D", "").isBlank())) {
            // Sem meio de pagamento informado: erro claro com o valor, em
            // vez do erro confuso de cartão inválido (Luhn de string vazia).
            throw new IllegalStateException("Saldo pendente de " + brl(saldo)
                    + " — escolha cartão ou PIX para quitar o saldo e concluir o check-out.");
        }
        if ("PIX".equalsIgnoreCase(meioPagamento)) {
            if (pagamento.confirmacaoImediataPix()) {
                PaymentProvider.PaymentResult pix = pagamento.criarPix(reserva.getId(), saldo);
                reserva.setPixCopiaCola(pix.pixCopiaCola());
                // Demonstração: o PIX do saldo é confirmado na hora.
                reserva.setPagoCom((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ") + "PIX (demonstração)");
            } else {
                PaymentProvider.PaymentResult pix =
                        pagamento.criarPix(reserva.getId(), saldo, pagadorDe(reserva, remoteIp));
                if (!pix.aprovado()) {
                    throw new IllegalStateException("Não consegui gerar o PIX: " + pix.motivo());
                }
                guardarClienteExterno(reserva, pix);
                reserva.setPixCopiaCola(pix.pixCopiaCola());
                reserva.setPixQrCodeImagem(pix.pixQrCodeImagem());
                reserva.setPagamentoSaldoExternoId(pix.pagamentoExternoId());
                reserva.setPixExpiraEm(agora().plus(PIX_MINUTOS));
                reserva.setPagoCom((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ") + "PIX (aguardando pagamento)");
                return BigDecimal.ZERO;
            }
        } else {
            String digitos;
            PaymentProvider.PaymentResult resultado;
            if (cartaoSalvoId != null) {
                // Cartão salvo só do dono da reserva (anti-IDOR no saldo).
                CartaoSalvo cartao = cartaoDoDono(reserva, cartaoSalvoId);
                resultado = cobrarCartaoSalvo(reserva.getId(), saldo, cartao, reserva, 1);
                digitos = cartao.getUltimos4();
            } else {
                digitos = numeroCartao == null ? "" : numeroCartao.replaceAll("\\D", "");
                if (!DemoPaymentProvider.luhnValido(digitos)) {
                    throw new IllegalArgumentException(erroCartaoInvalido());
                }
                PaymentProvider.CartaoDados dados = new PaymentProvider.CartaoDados(
                        numeroCartao, nomeTitular == null || nomeTitular.isBlank()
                        ? reserva.getHospedeNome() : nomeTitular, validade, cvv);
                resultado = pagamento.cobrarCartaoDados(reserva.getId(), saldo, dados,
                        pagadorDe(reserva, remoteIp), 1);
                digitos = dados.ultimos4();
            }
            if (!resultado.aprovado()) {
                throw new IllegalStateException("Pagamento do saldo recusado: " + resultado.motivo());
            }
            guardarClienteExterno(reserva, resultado);
            reserva.setPagoCom((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ")
                    + "Cartão •••• " + digitos);
        }
        reserva.setValorPago((reserva.getValorPago() == null ? BigDecimal.ZERO
                : reserva.getValorPago()).add(saldo));
        registrarAuditoria(reserva.getContaEmail(), "Hóspede", "PAGAMENTO_SALDO",
                "reserva:" + reserva.getId(), "", brl(saldo), "Saldo quitado.");
        return saldo;
    }

    /** Quita o saldo restante de uma reserva PAGA (check-in: "pagar o saldo agora"). */
    public Reserva quitarSaldo(String id, String meioPagamento, String numeroCartao, Long cartaoSalvoId) {
        travar();
        try {
            return quitarSaldo(id, meioPagamento, numeroCartao, cartaoSalvoId, null, null, null, null);
    
        } finally {
            destravar();
        }
    }

    /** Quita o saldo restante, com os dados completos do cartão (Asaas tokeniza no servidor). */
    public Reserva quitarSaldo(String id, String meioPagamento, String numeroCartao, Long cartaoSalvoId,
                              String nomeTitular, String validade, String cvv, String remoteIp) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Só é possível quitar o saldo de uma reserva paga e ativa.");
            }
            pagarSaldoRestante(reserva, meioPagamento, numeroCartao, cartaoSalvoId,
                    nomeTitular, validade, cvv, remoteIp);
            return reservasRepo.save(reserva);
    
        } finally {
            destravar();
        }
    }

    // ---- chegadas e saídas de hoje (recepção) ----------------------------

    public List<Map<String, Object>> chegadasHoje() {
        LocalDate dia = hoje();
        return reservasRepo.findByCheckin(dia).stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA)
                .sorted(Comparator.comparing(Reserva::getHospedeNome))
                .map(this::linhaMovimento).toList();
    }

    public List<Map<String, Object>> saidasHoje() {
        LocalDate dia = hoje();
        return reservasRepo.findByCheckout(dia).stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA || r.getStatus() == Reserva.Status.CONCLUIDA)
                .sorted(Comparator.comparing(Reserva::getHospedeNome))
                .map(this::linhaMovimento).toList();
    }

    private Map<String, Object> linhaMovimento(Reserva r) {
        Map<String, Object> linha = new LinkedHashMap<>();
        linha.put("reservaId", r.getId());
        linha.put("hospede", r.getHospedeNome());
        linha.put("quarto", r.getQuartoNumero());
        linha.put("checkin", r.getCheckin().toString());
        linha.put("checkout", r.getCheckout().toString());
        linha.put("status", r.getStatus().name());
        linha.put("checkinFeito", r.isCheckinFeito());
        linha.put("checkinRecepcaoFeito", r.isCheckinRecepcaoFeito());
        linha.put("checkoutFeito", r.isCheckoutFeito());
        linha.put("documento", mascararDocumento(r.getDocumento()));
        linha.put("telefone", mascararTelefone(r.getTelefone()));
        linha.put("horaChegada", r.getHoraChegadaPrevista() == null ? "" : r.getHoraChegadaPrevista());
        return linha;
    }

    public static String mascararDocumento(String documento) {
        if (documento == null || documento.isBlank()) return "";
        String d = documento.replaceAll("[^0-9A-Za-z]", "");
        if (d.length() <= 4) return "••••";
        return "•••" + d.substring(d.length() - 4);
    }

    public static String mascararTelefone(String telefone) {
        if (telefone == null || telefone.isBlank()) return "";
        String d = telefone.replaceAll("\\D", "");
        if (d.length() <= 4) return "••••";
        return "•••" + d.substring(d.length() - 4);
    }

    // ---- extrato ao vivo / ficar mais dias -------------------------------

    public Reserva lancarConsumo(String reservaId, String descricao, BigDecimal valor) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(reservaId);
            validarConsumo(reserva, descricao, valor);
            reserva.addConsumo(new Consumo(descricao.trim(), valor, agora()));
            return reservasRepo.save(reserva);
    
        } finally {
            destravar();
        }
    }

    private void validarConsumo(Reserva reserva, String descricao, BigDecimal valor) {
        if (reserva.getStatus() != Reserva.Status.PAGA) {
            throw new IllegalStateException("Só é possível lançar consumo numa reserva paga e ativa.");
        }
        if (descricao == null || descricao.isBlank() || descricao.trim().length() > 200
                || valor == null || valor.signum() <= 0
                || valor.compareTo(new BigDecimal("50000")) > 0) {
            throw new IllegalArgumentException(
                    "Informe descrição (até 200 caracteres) e valor entre R$ 0,01 e R$ 50.000.");
        }
    }

    /**
     * Lançamento de consumo no fólio pela EQUIPE (lote 2, história 1):
     * só Recepção, Spa e Concierge (e a direção) lançam, e só em reserva
     * HOSPEDADA (check-in feito — online ou na recepção). Registra
     * descrição, valor, setor de origem, data/hora e responsável (a conta
     * logada). Reserva só PAGA, sem check-in, é rejeitada (409).
     * O lançamento interno (3 args) continua sem a trava de hospedagem:
     * é o caminho dos pedidos do hóspede antes do check-in.
     */
    public Reserva lancarConsumo(String reservaId, String descricao, BigDecimal valor,
                                 String setor, String cargo, String setorChamador, String usuario) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeLancarConsumo(cargo, setorChamador)) {
                throw new AcessoNegadoException("Só a Recepção, o Spa e o Concierge lançam consumos no fólio.");
            }
            Reserva reserva = buscarReservaOuErro(reservaId);
            if (!reserva.isHospedada()) {
                throw new IllegalStateException("Só é possível lançar consumo numa reserva hospedada (check-in feito).");
            }
            validarConsumo(reserva, descricao, valor);
            String setorNormalizado = normalizarSetorConsumo(setor, cargo, setorChamador);
            Consumo consumo = new Consumo(descricao.trim(), valor, agora());
            consumo.setSetor(setorNormalizado);
            consumo.setResponsavel(usuario == null ? cargo : cargo + " (" + usuario + ")");
            reserva.addConsumo(consumo);
            Reserva salva = reservasRepo.save(reserva);
            registrarAuditoria(usuario, cargo, "CONSUMO_LANCADO", "reserva:" + reservaId,
                    "", brl(valor), "Consumo lançado: " + descricao.trim() + " (" + setorNormalizado + ").");
            return salva;
    
        } finally {
            destravar();
        }
    }

    /** Setor do lançamento: o da própria equipe; Gerente Geral e
     *  Proprietário podem informar qualquer um dos três. Sem setor
     *  informado, vale o setor de quem lançou. */
    private String normalizarSetorConsumo(String setor, String cargo, String setorChamador) {
        String pedido = setor == null ? "" : setor.trim();
        if (!pedido.isBlank()) {
            String norm = switch (pedido) {
                case "Recepção e Reservas" -> "Recepção";
                case "Spa e Massagem" -> "Spa";
                default -> pedido;
            };
            if (!"Recepção".equals(norm) && !"Spa".equals(norm) && !"Concierge".equals(norm)) {
                throw new IllegalArgumentException("O setor do consumo é Recepção, Spa ou Concierge.");
            }
            boolean direcao = com.imperialpalace.auth.AuthService.ehDirecaoMaxima(cargo);
            if (!direcao) {
                String proprio = switch (com.imperialpalace.auth.AuthService.perfilEquipe(cargo, setorChamador)) {
                    case "recepcao" -> "Recepção";
                    case "spa" -> "Spa";
                    case "concierge" -> "Concierge";
                    default -> "";
                };
                if (!norm.equals(proprio)) {
                    throw new AcessoNegadoException("Você só pode lançar consumos do seu setor (" + proprio + ").");
                }
            }
            return norm;
        }
        String perfil = com.imperialpalace.auth.AuthService.perfilEquipe(cargo, setorChamador);
        return switch (perfil) {
            case "recepcao" -> "Recepção";
            case "spa" -> "Spa";
            case "concierge" -> "Concierge";
            default -> throw new IllegalArgumentException("Informe o setor do consumo (Recepção, Spa ou Concierge).");
        };
    }

    /** Pedido no quarto / frigobar: item da lista, com preço por unidade e quantidade. */
    public Reserva pedirNoQuarto(String reservaId, String item, int quantidade) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(reservaId);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Faça o pagamento da reserva antes de pedir no quarto.");
            }
            BigDecimal preco = FRIGOBAR.get(item);
            if (preco == null) {
                throw new IllegalArgumentException("Item indisponível: " + item
                        + ". Itens: " + String.join(", ", FRIGOBAR.keySet()));
            }
            if (quantidade < 1 || quantidade > 20) {
                throw new IllegalArgumentException("Quantidade de 1 a 20.");
            }
            reserva.addConsumo(new Consumo(item, preco, quantidade, agora()));
            Reserva salva = reservasRepo.save(reserva);
            registrarAuditoria(reserva.getContaEmail(), "Hóspede", "PEDIDO_QUARTO",
                    "reserva:" + reservaId, "", brl(preco.multiply(BigDecimal.valueOf(quantidade))),
                    "Pedido no quarto: " + quantidade + "× " + item + ".");
            return salva;
    
        } finally {
            destravar();
        }
    }

    /**
     * Remover 1 unidade de um consumo do extrato (botão −; zera e some a linha).
     * Igual ao comportamento do site ao vivo: só depois do pagamento.
     */
    public Reserva removerConsumo(String reservaId, String item) {
        travar();
        try {
            return removerConsumo(reservaId, item, null, null, false);
    
        } finally {
            destravar();
        }
    }

    /**
     * Remover consumo com RBAC: hóspede (equipe=false) só remove itens do
     * frigobar/pedido dele; consumo lançado pela equipe só Recepção/Direção
     * remove (equipe=true exige podeRemoverConsumoEquipe no controller).
     */
    public Reserva removerConsumo(String reservaId, String item, String usuario,
                                  String cargo, boolean equipe) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(reservaId);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Faça o pagamento da reserva antes de ajustar o extrato.");
            }
            Consumo linha = reserva.getConsumos().stream()
                    .filter(c -> c.getDescricao().equals(item))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Item não encontrado no extrato."));
            if (!equipe && linha.getSetor() != null && !linha.getSetor().isBlank()) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Este consumo foi lançado pela equipe (" + linha.getSetor()
                                + ") — para remover, fale com a Recepção.");
            }
            linha.setQuantidade(linha.getQuantidade() - 1);
            if (linha.getQuantidade() <= 0) {
                reserva.getConsumos().remove(linha);
            }
            Reserva salva = reservasRepo.save(reserva);
            registrarAuditoria(usuario != null ? usuario : reserva.getContaEmail(),
                    cargo != null ? cargo : "Hóspede", "CONSUMO_REMOVIDO",
                    "reserva:" + reservaId, item, "", "Uma unidade removida do extrato.");
            return salva;
    
        } finally {
            destravar();
        }
    }

    /** Lista de usuários para os filtros do painel administrativo (só liderança). */
    public List<Map<String, Object>> listarUsuarios() {
        return listarUsuarios(0, 100);
    }

    public List<Map<String, Object>> listarUsuarios(int pagina, int tamanho) {
        int tam = Math.max(1, Math.min(100, tamanho));
        return contasRepo.findAllByOrderByEmailAsc(PageRequest.of(Math.max(0, pagina), tam))
                .stream().map(c -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("usuario", c.getEmail());
            linha.put("nome", c.getNome());
            linha.put("cargo", c.getCargo() == null ? "" : c.getCargo());
            linha.put("setor", c.getSetor() == null ? "" : c.getSetor());
            linha.put("tipo", "GUEST".equals(c.getTipo()) ? "Hóspede" : "Equipe");
            linha.put("plano", c.getPlano());
            linha.put("pontos", c.getPontos());
            return linha;
        }).toList();
    }

    public record ExtensaoResult(boolean conflito, String mensagem,
                                 Integer quartoSugerido, Reserva reserva) {}

    /**
     * Ficar mais dias. Se o quarto atual estiver ocupado no período novo,
     * NÃO dá erro seco: devolve conflito=true sugerindo outro quarto do
     * mesmo padrão e andar (mesma regra da criação de reserva).
     * Para aceitar a troca, chame novamente com aceitarTrocaPara=<sugerido>.
     */
    public ExtensaoResult ficarMaisDias(String id, int diasAdicionais, Integer aceitarTrocaPara) {
        travar();
        try {
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Só é possível ficar mais dias numa reserva paga e ativa.");
            }
            if (diasAdicionais < 1 || diasAdicionais > 30) {
                throw new IllegalArgumentException("A extensão vai de 1 a 30 dias por vez.");
            }
            if (ChronoUnit.DAYS.between(reserva.getCheckin(),
                    reserva.getCheckout().plusDays(diasAdicionais)) > MAX_NOITES) {
                throw new IllegalArgumentException("A estadia total é de no máximo "
                        + MAX_NOITES + " noites.");
            }
            if (aceitarTrocaPara != null) {
                Quarto alvo = quarto(aceitarTrocaPara)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Quarto " + aceitarTrocaPara + " não existe."));
                if (reserva.getHospedes() > alvo.getCapacidade()) {
                    throw new IllegalArgumentException("O quarto " + aceitarTrocaPara
                            + " é para até " + alvo.getCapacidade() + " hóspedes.");
                }
            }
            LocalDate novoCheckout = reserva.getCheckout().plusDays(diasAdicionais);
            LocalDate checkoutAntigo = reserva.getCheckout();
            int quartoAlvo = aceitarTrocaPara != null ? aceitarTrocaPara : reserva.getQuartoNumero();
            if (quartoOcupado(quartoAlvo, reserva.getCheckout(), novoCheckout, reserva.getId())) {
                if (aceitarTrocaPara == null) {
                    int sugerido = quarto(reserva.getQuartoNumero())
                            .map(q -> sugerirAlternativo(q, reserva.getCheckout(), novoCheckout))
                            .orElse(-1);
                    String mensagem = sugerido > 0
                            ? "O " + reserva.getQuartoNumero() + " está ocupado amanhã. Quer mudar para o " + sugerido + "?"
                            : "O " + reserva.getQuartoNumero() + " está ocupado amanhã e não há outro quarto livre nesse período. Fale com a recepção.";
                    return new ExtensaoResult(true, mensagem, sugerido > 0 ? sugerido : null, reserva);
                }
                throw new IllegalStateException("O quarto " + aceitarTrocaPara + " também está ocupado nesse período.");
            }
            if (aceitarTrocaPara != null && aceitarTrocaPara != reserva.getQuartoNumero()) {
                int antigo = reserva.getQuartoNumero();
                reserva.setQuartoNumero(aceitarTrocaPara);
                reserva.setChaveDigital("IP-" + aceitarTrocaPara + "-"
                        + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase());
                reserva.setChaveLiberada(false);
                reserva.setCheckout(novoCheckout);
                alertasRepo.save(new Alerta("mensageiro",
                        "Vá ao quarto " + antigo + " às 11h ajudar o cliente a levar as malas para o quarto " + aceitarTrocaPara + ".",
                        agora()));
            } else {
                reserva.setCheckout(novoCheckout);
            }
            // As noites novas entram com o preço delas (fim de semana/
            // temporada); as noites antigas mantêm o preço travado. Se houve
            // troca de quarto, as noites novas são no quarto novo.
            Quarto quartoExtensao = quarto(quartoAlvo)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoAlvo + " não existe."));
            List<PrecoNoite> precos = reserva.getPrecosNoite() == null
                    ? new ArrayList<>() : new ArrayList<>(reserva.getPrecosNoite());
            if (precos.isEmpty()) {
                // Reserva antiga, sem detalhamento: reconstrói a estadia toda.
                precos = calcularPrecosNoite(quartoExtensao, reserva.getCheckin(), novoCheckout);
            } else {
                for (LocalDate d = checkoutAntigo; d.isBefore(novoCheckout); d = d.plusDays(1)) {
                    precos.add(new PrecoNoite(d, precoPorNoite(quartoExtensao, d)));
                }
            }
            reserva.setPrecosNoite(precos);
            // O desconto do plano acompanha as diárias novas (sem plano = sem desconto).
            Plano plano = Plano.de(reserva.getPlano());
            reserva.setDescontoPlano(plano == null ? BigDecimal.ZERO
                    : reserva.totalDiarias().multiply(plano.getDesconto())
                            .setScale(2, RoundingMode.HALF_UP));
            recalcularDescontoCupom(reserva);
            reserva.setChaveExpiraEm(novoCheckout.atTime(14, 0).atZone(ZONA).toInstant());
            reservasRepo.save(reserva);
            registrarAuditoria(reserva.getContaEmail(), "Hóspede", "FICAR_MAIS_DIAS",
                    "reserva:" + reserva.getId(), checkoutAntigo.toString(), novoCheckout.toString(),
                    "Estadia estendida em " + diasAdicionais + " dia(s).");
            return new ExtensaoResult(false,
                    "Estadia estendida até " + novoCheckout + ". A diferença entra no extrato e é paga no check-out.",
                    null, reserva);
    
        } finally {
            destravar();
        }
    }

    // ---- precificação dinâmica e cupons (lote 2, história 3) --------

    /** Configuração vigente (cria a linha padrão na primeira vez). */
    private ConfigPreco configPreco() {
        return configPrecoRepo.findById(1L)
                .orElseGet(() -> configPrecoRepo.save(new ConfigPreco()));
    }

    /** Multiplicador de UMA noite: fim de semana (sex/sáb, se ativo) ou
     *  temporada — vale o MAIOR dos dois, nunca os dois somados. */
    private BigDecimal multiplicadorDaNoite(LocalDate data) {
        BigDecimal mult = BigDecimal.ONE;
        ConfigPreco cfg = configPreco();
        if (cfg.isFimSemanaAtivo()
                && (data.getDayOfWeek() == DayOfWeek.FRIDAY || data.getDayOfWeek() == DayOfWeek.SATURDAY)) {
            mult = mult.max(cfg.getMultiplicadorFimSemana() == null
                    ? BigDecimal.ONE : cfg.getMultiplicadorFimSemana());
        }
        for (Temporada t : temporadasRepo.findAll()) {
            if (t.getInicio() != null && t.getFim() != null
                    && !data.isBefore(t.getInicio()) && !data.isAfter(t.getFim())) {
                mult = mult.max(t.getMultiplicador() == null ? BigDecimal.ONE : t.getMultiplicador());
            }
        }
        return mult;
    }

    /** Nome da temporada que cobre a noite ("" quando nenhuma). */
    private String temporadaDaNoite(LocalDate data) {
        for (Temporada t : temporadasRepo.findAll()) {
            if (t.getInicio() != null && t.getFim() != null
                    && !data.isBefore(t.getInicio()) && !data.isAfter(t.getFim())) {
                return t.getNome() == null ? "" : t.getNome();
            }
        }
        return "";
    }

    /** Preço de UMA noite: diária efetiva do quarto × multiplicador. */
    public BigDecimal precoPorNoite(Quarto quarto, LocalDate data) {
        return quarto.diariaEfetiva().multiply(multiplicadorDaNoite(data))
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** Preços travados de cada noite de uma estadia (para guardar na reserva). */
    private List<PrecoNoite> calcularPrecosNoite(Quarto quarto, LocalDate checkin, LocalDate checkout) {
        List<PrecoNoite> noites = new ArrayList<>();
        for (LocalDate d = checkin; d.isBefore(checkout); d = d.plusDays(1)) {
            noites.add(new PrecoNoite(d, precoPorNoite(quarto, d)));
        }
        return noites;
    }

    /** Detalhamento por noite para a revisão da reserva (público: o
     *  hóspede vê o preço final exato antes de fechar). */
    public List<Map<String, Object>> precosNoite(int quartoNumero, LocalDate checkin, LocalDate checkout) {
        Quarto quarto = quarto(quartoNumero)
                .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoNumero + " não existe."));
        validarPeriodo(checkin, checkout, false);
        List<Map<String, Object>> noites = new ArrayList<>();
        for (LocalDate d = checkin; d.isBefore(checkout); d = d.plusDays(1)) {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("data", d.toString());
            linha.put("valor", precoPorNoite(quarto, d));
            linha.put("fimDeSemana", d.getDayOfWeek() == DayOfWeek.FRIDAY
                    || d.getDayOfWeek() == DayOfWeek.SATURDAY);
            linha.put("temporada", temporadaDaNoite(d));
            noites.add(linha);
        }
        return noites;
    }

    /** Precificação vigente + temporadas (para o painel do Gerente Geral). */
    public Map<String, Object> precificacao() {
        ConfigPreco cfg = configPreco();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fimSemanaAtivo", cfg.isFimSemanaAtivo());
        out.put("multiplicadorFimSemana", cfg.getMultiplicadorFimSemana());
        out.put("temporadas", temporadasRepo.findAll().stream().map(t -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("id", t.getId());
            linha.put("nome", t.getNome());
            linha.put("inicio", t.getInicio() == null ? "" : t.getInicio().toString());
            linha.put("fim", t.getFim() == null ? "" : t.getFim().toString());
            linha.put("multiplicador", t.getMultiplicador());
            return linha;
        }).toList());
        return out;
    }

    /** Salva a precificação — só o Gerente Geral. As temporadas são
     *  substituídas por inteiro pela lista enviada. */
    public Map<String, Object> salvarPrecificacao(String cargo, String usuario,
                                                  boolean fimSemanaAtivo, BigDecimal multiplicador,
                                                  List<Temporada> temporadas) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new AcessoNegadoException("Só o Gerente Geral configura a precificação.");
        }
        if (multiplicador == null || multiplicador.compareTo(BigDecimal.ONE) < 0
                || multiplicador.compareTo(new BigDecimal("3")) > 0) {
            throw new IllegalArgumentException("O multiplicador de fim de semana precisa estar entre 1,0 e 3,0.");
        }
        if (temporadas != null && temporadas.size() > 20) {
            throw new IllegalArgumentException("No máximo 20 temporadas.");
        }
        List<Temporada> novas = new ArrayList<>();
        if (temporadas != null) {
            for (Temporada t : temporadas) {
                if (t.getNome() == null || t.getNome().isBlank()) {
                    throw new IllegalArgumentException("Toda temporada precisa de um nome.");
                }
                if (t.getInicio() == null || t.getFim() == null || t.getFim().isBefore(t.getInicio())) {
                    throw new IllegalArgumentException("Temporada \"" + t.getNome().trim()
                            + "\": o fim precisa ser depois do início.");
                }
                if (t.getMultiplicador() == null || t.getMultiplicador().compareTo(BigDecimal.ONE) < 0
                        || t.getMultiplicador().compareTo(new BigDecimal("3")) > 0) {
                    throw new IllegalArgumentException("Temporada \"" + t.getNome().trim()
                            + "\": o multiplicador precisa estar entre 1,0 e 3,0.");
                }
                Temporada nova = new Temporada();
                if (t.getNome().trim().length() > 80) {
                    throw new IllegalArgumentException("Nome da temporada longo demais.");
                }
                nova.setNome(t.getNome().trim());
                nova.setInicio(t.getInicio());
                nova.setFim(t.getFim());
                nova.setMultiplicador(t.getMultiplicador().setScale(2, RoundingMode.HALF_UP));
                novas.add(nova);
            }
        }
        ConfigPreco cfg = configPreco();
        BigDecimal antigo = cfg.getMultiplicadorFimSemana();
        cfg.setFimSemanaAtivo(fimSemanaAtivo);
        cfg.setMultiplicadorFimSemana(multiplicador.setScale(2, RoundingMode.HALF_UP));
        configPrecoRepo.save(cfg);
        temporadasRepo.deleteAll();
        temporadasRepo.saveAll(novas);
        registrarAuditoria(usuario, cargo, "PRECIFICACAO", "precificacao",
                "fim de semana " + (antigo == null ? "—" : antigo + "×"),
                "fim de semana " + (fimSemanaAtivo ? multiplicador + "×" : "desligado")
                        + ", " + novas.size() + " temporada(s)",
                "Precificação alterada pelo Gerente Geral.");
        return precificacao();
    }

    // ---- cupons promocionais (lote 2, história 3) ----

    public List<Cupom> listarCupons(String cargo) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new AcessoNegadoException("Só o Gerente Geral gerencia cupons.");
        }
        return cuponsRepo.findAll();
    }

    public Cupom criarCupom(String cargo, String usuario, Cupom dados) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new AcessoNegadoException("Só o Gerente Geral cria cupons.");
        }
        validarCupomDados(dados, null);
        Cupom c = new Cupom();
        copiarCupom(dados, c);
        c.setUsos(0);
        Cupom salvo = cuponsRepo.save(c);
        registrarAuditoria(usuario, cargo, "CUPOM_CRIADO", "cupom:" + salvo.getCodigo(), "",
                salvo.getCodigo() + " (" + salvo.getTipo() + " " + salvo.getValor() + ")",
                "Cupom criado pelo Gerente Geral.");
        return salvo;
    }

    public Cupom atualizarCupom(String cargo, String usuario, long id, Cupom dados) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new AcessoNegadoException("Só o Gerente Geral edita cupons.");
        }
        Cupom c = cuponsRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cupom não encontrado."));
        validarCupomDados(dados, id);
        String antes = c.getCodigo() + " (" + c.getTipo() + " " + c.getValor()
                + ", " + (c.isAtivo() ? "ativo" : "inativo") + ")";
        copiarCupom(dados, c);
        Cupom salvo = cuponsRepo.save(c);
        registrarAuditoria(usuario, cargo, "CUPOM_EDITADO", "cupom:" + salvo.getCodigo(), antes,
                salvo.getCodigo() + " (" + salvo.getTipo() + " " + salvo.getValor()
                        + ", " + (salvo.isAtivo() ? "ativo" : "inativo") + ")",
                "Cupom editado pelo Gerente Geral.");
        return salvo;
    }

    public void removerCupom(String cargo, String usuario, long id) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new AcessoNegadoException("Só o Gerente Geral remove cupons.");
        }
        Cupom c = cuponsRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cupom não encontrado."));
        cuponsRepo.delete(c);
        registrarAuditoria(usuario, cargo, "CUPOM_REMOVIDO", "cupom:" + c.getCodigo(), c.getCodigo(), "",
                "Cupom removido pelo Gerente Geral.");
    }

    private void copiarCupom(Cupom origem, Cupom destino) {
        destino.setCodigo(origem.getCodigo().trim().toUpperCase());
        destino.setTipo(origem.getTipo());
        destino.setValor(origem.getValor().setScale(2, RoundingMode.HALF_UP));
        destino.setValidadeInicio(origem.getValidadeInicio());
        destino.setValidadeFim(origem.getValidadeFim());
        destino.setLimiteUsos(origem.getLimiteUsos());
        destino.setValorMinimo(origem.getValorMinimo() == null ? BigDecimal.ZERO : origem.getValorMinimo());
        destino.setAtivo(origem.isAtivo());
    }

    private void validarCupomDados(Cupom dados, Long ignorarId) {
        if (dados == null || dados.getCodigo() == null || dados.getCodigo().isBlank()) {
            throw new IllegalArgumentException("Informe o código do cupom.");
        }
        String codigo = dados.getCodigo().trim().toUpperCase();
        cuponsRepo.findByCodigoIgnoreCase(codigo).ifPresent(existente -> {
            if (ignorarId == null || !existente.getId().equals(ignorarId)) {
                throw new IllegalArgumentException("Já existe um cupom com o código " + codigo + ".");
            }
        });
        if (!"PERCENTUAL".equals(dados.getTipo()) && !"FIXO".equals(dados.getTipo())) {
            throw new IllegalArgumentException("O tipo do cupom é PERCENTUAL ou FIXO.");
        }
        if (dados.getValor() == null || dados.getValor().signum() <= 0) {
            throw new IllegalArgumentException("Informe o valor do desconto.");
        }
        if ("PERCENTUAL".equals(dados.getTipo()) && dados.getValor().compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("O desconto percentual vai até 100%.");
        }
        if (dados.getValidadeInicio() == null || dados.getValidadeFim() == null
                || dados.getValidadeFim().isBefore(dados.getValidadeInicio())) {
            throw new IllegalArgumentException("A validade precisa ter início e fim, com o fim depois do início.");
        }
        if (dados.getLimiteUsos() != null && dados.getLimiteUsos() < 1) {
            throw new IllegalArgumentException("O limite de usos precisa ser ao menos 1 (ou vazio, para ilimitado).");
        }
        if (dados.getValorMinimo() != null && dados.getValorMinimo().signum() < 0) {
            throw new IllegalArgumentException("O valor mínimo não pode ser negativo.");
        }
    }

    public record ValidacaoCupom(boolean valido, String codigo, String tipo, BigDecimal valor,
                                 BigDecimal desconto, BigDecimal subtotal, String mensagem) {}

    /** Valida um cupom para um subtotal de diárias (após o desconto do
     *  plano). Expirado ou inexistente → inválido, sem alterar o valor. */
    public ValidacaoCupom validarCupom(String codigo, BigDecimal subtotalAposPlano) {
        BigDecimal subtotal = subtotalAposPlano == null ? BigDecimal.ZERO : subtotalAposPlano;
        if (codigo == null || codigo.isBlank()) {
            return new ValidacaoCupom(false, "", "", BigDecimal.ZERO, BigDecimal.ZERO, subtotal,
                    "Informe o código do cupom.");
        }
        String cod = codigo.trim().toUpperCase();
        Optional<Cupom> opt = cuponsRepo.findByCodigoIgnoreCase(cod);
        if (opt.isEmpty()) {
            return new ValidacaoCupom(false, cod, "", BigDecimal.ZERO, BigDecimal.ZERO, subtotal,
                    "Cupom não encontrado — confira o código.");
        }
        Cupom c = opt.get();
        if (!c.isAtivo()) {
            return new ValidacaoCupom(false, cod, c.getTipo(), c.getValor(), BigDecimal.ZERO, subtotal,
                    "Este cupom está desativado.");
        }
        LocalDate dia = hoje();
        if (dia.isBefore(c.getValidadeInicio())) {
            return new ValidacaoCupom(false, cod, c.getTipo(), c.getValor(), BigDecimal.ZERO, subtotal,
                    "Este cupom ainda não está válido (vale a partir de " + dataBr(c.getValidadeInicio()) + ").");
        }
        if (dia.isAfter(c.getValidadeFim())) {
            return new ValidacaoCupom(false, cod, c.getTipo(), c.getValor(), BigDecimal.ZERO, subtotal,
                    "Este cupom expirou em " + dataBr(c.getValidadeFim()) + ".");
        }
        if (c.getLimiteUsos() != null && c.getUsos() >= c.getLimiteUsos()) {
            return new ValidacaoCupom(false, cod, c.getTipo(), c.getValor(), BigDecimal.ZERO, subtotal,
                    "Este cupom atingiu o limite de usos.");
        }
        BigDecimal minimo = c.getValorMinimo() == null ? BigDecimal.ZERO : c.getValorMinimo();
        if (subtotal.compareTo(minimo) < 0) {
            return new ValidacaoCupom(false, cod, c.getTipo(), c.getValor(), BigDecimal.ZERO, subtotal,
                    "Este cupom exige uma reserva de pelo menos " + brl(minimo) + " em diárias.");
        }
        BigDecimal desconto = descontoDoCupom(c, subtotal);
        return new ValidacaoCupom(true, c.getCodigo(), c.getTipo(), c.getValor(), desconto, subtotal,
                "Cupom aplicado: desconto de " + brl(desconto) + ".");
    }

    /** Desconto do cupom sobre o subtotal: % do subtotal ou valor fixo
     *  (nunca acima do subtotal). */
    private BigDecimal descontoDoCupom(Cupom c, BigDecimal subtotal) {
        if ("FIXO".equals(c.getTipo())) {
            return c.getValor().min(subtotal).setScale(2, RoundingMode.HALF_UP);
        }
        return subtotal.multiply(c.getValor()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    /** Validação para a revisão da reserva: calcula o subtotal das
     *  diárias (por noite, menos o desconto do plano) e valida o cupom. */
    public ValidacaoCupom validarCupomParaReserva(String codigo, int quartoNumero,
                                                  LocalDate checkin, LocalDate checkout, String planoNome) {
        Quarto quarto = quarto(quartoNumero)
                .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoNumero + " não existe."));
        validarPeriodo(checkin, checkout, true);
        BigDecimal totalDiarias = calcularPrecosNoite(quarto, checkin, checkout).stream()
                .map(PrecoNoite::getValor).reduce(BigDecimal.ZERO, BigDecimal::add);
        Plano plano = Plano.de(planoNome);
        BigDecimal descontoPlano = plano == null ? BigDecimal.ZERO
                : totalDiarias.multiply(plano.getDesconto()).setScale(2, RoundingMode.HALF_UP);
        return validarCupom(codigo, totalDiarias.subtract(descontoPlano).max(BigDecimal.ZERO));
    }

    /** Recalcula o desconto do cupom quando as diárias mudam (troca de
     *  datas, ficar mais dias). O cupom já era válido na reserva — não
     *  revalida validade/limite aqui; só o valor (percentual acompanha
     *  o novo subtotal, fixo fica limitado a ele). */
    private void recalcularDescontoCupom(Reserva reserva) {
        if (reserva.getCupomCodigo() == null || reserva.getCupomCodigo().isBlank()) {
            reserva.setDescontoCupom(BigDecimal.ZERO);
            return;
        }
        BigDecimal base = reserva.totalDiarias()
                .subtract(reserva.getDescontoPlano() == null ? BigDecimal.ZERO : reserva.getDescontoPlano())
                .max(BigDecimal.ZERO);
        ValidacaoCupom v = validarCupom(reserva.getCupomCodigo(), base);
        if (!v.valido()) {
            // Cupom venceu/estourou: sai da reserva na alteração.
            reserva.setDescontoCupom(BigDecimal.ZERO);
            reserva.setCupomCodigo(null);
            return;
        }
        reserva.setDescontoCupom(v.desconto());
    }

    /** Contabiliza o uso do cupom UMA vez, no pagamento da reserva. */
    private void contabilizarUsoCupom(Reserva reserva) {
        if (reserva.getCupomCodigo() == null || reserva.getCupomCodigo().isBlank()
                || reserva.isCupomUsoContabilizado()) {
            return;
        }
        cuponsRepo.findByCodigoIgnoreCase(reserva.getCupomCodigo()).ifPresent(c -> {
            c.setUsos(c.getUsos() + 1);
            cuponsRepo.save(c);
        });
        reserva.setCupomUsoContabilizado(true);
    }

    // ---- upgrade / realocação de quarto (lote 2, história 2) ----

    /**
     * Transfere a reserva para outro quarto (Recepção e Gerente Geral).
     * As noites restantes passam a valer o preço do quarto novo, noite a
     * noite (fim de semana/temporada contam); o desconto do plano e o
     * cupom são recalculados e a diferença entra na conta (mesmo padrão
     * da troca de datas — diárias + taxa de 10%: ex.: Deluxe R$ 500 →
     * Vista Piscina R$ 780 por 2 noites restantes = +R$ 560,00 de diárias
     * e +R$ 616,00 na conta). Quarto mais barato vira crédito no extrato.
     * Isentar a diferença é só do Gerente Geral (o hóspede continua
     * pagando o preço antigo no quarto novo). O quarto antigo vai para
     * "Aguardando Limpeza" se o hóspede já fez check-in; senão, volta
     * livre para venda. A chave digital mantém o número do quarto do
     * pagamento (mesma limitação aceita na troca de datas).
     */
    public Reserva realocarReserva(String id, int novoQuartoNumero, boolean isentarDiferenca,
                                   String motivo, String cargo, String setor, String usuario) {
        travar();
        try {
            if (!com.imperialpalace.auth.AuthService.podeRealocar(cargo, setor)) {
                throw new AcessoNegadoException("Só a Recepção e o Gerente Geral podem realocar hóspedes.");
            }
            if (isentarDiferenca && !com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
                throw new AcessoNegadoException("Só o Gerente Geral pode isentar a diferença da realocação.");
            }
            if (motivo != null && motivo.length() > 500) {
                throw new IllegalArgumentException("Motivo longo demais (até 500 caracteres).");
            }
            Reserva reserva = buscarReservaOuErro(id);
            if (reserva.getStatus() != Reserva.Status.PAGA) {
                throw new IllegalStateException("Só é possível realocar uma reserva confirmada (paga).");
            }
            if (reserva.isCheckoutFeito()) {
                throw new IllegalStateException("Esta estadia já foi concluída — não é possível realocar.");
            }
            int antigoNumero = reserva.getQuartoNumero();
            if (novoQuartoNumero == antigoNumero) {
                throw new IllegalArgumentException("O hóspede já está no quarto " + novoQuartoNumero + ".");
            }
            Quarto novo = quarto(novoQuartoNumero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + novoQuartoNumero + " não existe."));
            Quarto antigo = quarto(antigoNumero)
                    .orElseThrow(() -> new IllegalArgumentException("Quarto " + antigoNumero + " não existe."));
            if (novo.isEmManutencao()) {
                throw new IllegalStateException("O quarto " + novoQuartoNumero + " está em manutenção.");
            }
            if (novo.isEmLimpeza()) {
                throw new IllegalStateException("O quarto " + novoQuartoNumero + " está aguardando limpeza.");
            }
            if (novo.getCapacidade() < reserva.getHospedes()) {
                throw new IllegalArgumentException("O quarto " + novoQuartoNumero + " é para até "
                        + novo.getCapacidade() + " hóspedes — a reserva tem " + reserva.getHospedes() + ".");
            }
            if (quartoOcupado(novoQuartoNumero, reserva.getCheckin(), reserva.getCheckout(), reserva.getId())) {
                throw new IllegalStateException("O quarto " + novoQuartoNumero + " está ocupado nesse período.");
            }
            // Noites restantes: de hoje (ou do check-in, se a chegada é futura) até o check-out.
            LocalDate inicioRestante = hoje().isAfter(reserva.getCheckin()) ? hoje() : reserva.getCheckin();
            BigDecimal deltaDiarias = BigDecimal.ZERO;
            for (LocalDate d = inicioRestante; d.isBefore(reserva.getCheckout()); d = d.plusDays(1)) {
                deltaDiarias = deltaDiarias.add(
                        precoPorNoite(novo, d).subtract(precoPorNoite(antigo, d)));
            }
            deltaDiarias = deltaDiarias.setScale(2, RoundingMode.HALF_UP);
            BigDecimal totalAntigo = reserva.totalAPagar();
            BigDecimal diferencaAplicada = BigDecimal.ZERO;
            if (!isentarDiferenca) {
                // As noites restantes passam a valer o preço do quarto novo
                // (o total das diárias, o desconto do plano e o cupom são
                // recalculados — mesmo padrão da troca de datas, para o saldo
                // continuar certo). A diferença a pagar é o aumento do total
                // (diárias + taxa de 10% sobre elas).
                List<PrecoNoite> precos = reserva.getPrecosNoite() == null
                        ? new ArrayList<>() : new ArrayList<>(reserva.getPrecosNoite());
                if (precos.isEmpty()) {
                    // Reserva antiga, sem detalhamento: reconstrói a estadia.
                    precos = calcularPrecosNoite(antigo, reserva.getCheckin(), reserva.getCheckout());
                }
                List<PrecoNoite> atualizados = new ArrayList<>();
                for (PrecoNoite p : precos) {
                    if (!p.getData().isBefore(inicioRestante)) {
                        atualizados.add(new PrecoNoite(p.getData(), precoPorNoite(novo, p.getData())));
                    } else {
                        atualizados.add(p);
                    }
                }
                reserva.setPrecosNoite(atualizados);
                Plano plano = Plano.de(reserva.getPlano());
                reserva.setDescontoPlano(plano == null ? BigDecimal.ZERO
                        : reserva.totalDiarias().multiply(plano.getDesconto())
                                .setScale(2, RoundingMode.HALF_UP));
                recalcularDescontoCupom(reserva);
                BigDecimal deltaTotal = reserva.totalAPagar().subtract(totalAntigo)
                        .setScale(2, RoundingMode.HALF_UP);
                diferencaAplicada = deltaTotal;
                if (deltaTotal.signum() > 0) {
                    reserva.setDiferencaPendente((reserva.getDiferencaPendente() == null
                            ? BigDecimal.ZERO : reserva.getDiferencaPendente()).add(deltaTotal));
                } else if (deltaTotal.signum() < 0) {
                    // Quarto mais barato: o crédito abate primeiro uma diferença
                    // pendente; o resto vira crédito no extrato.
                    BigDecimal credito = deltaTotal.negate();
                    BigDecimal pendente = reserva.getDiferencaPendente() == null
                            ? BigDecimal.ZERO : reserva.getDiferencaPendente();
                    if (pendente.compareTo(credito) >= 0) {
                        reserva.setDiferencaPendente(pendente.subtract(credito));
                    } else {
                        reserva.setDiferencaPendente(BigDecimal.ZERO);
                        reserva.setCreditoAlteracao((reserva.getCreditoAlteracao() == null
                                ? BigDecimal.ZERO : reserva.getCreditoAlteracao()).add(credito.subtract(pendente)));
                    }
                }
            }
            boolean hospedada = reserva.isHospedada();
            reserva.setQuartoNumero(novoQuartoNumero);
            reserva.setDiaria(novo.diariaEfetiva());
            // Quarto novo = chave nova.
            reserva.setChaveDigital("IP-" + novoQuartoNumero + "-"
                    + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase());
            reserva.setChaveLiberada(false);
            reservasRepo.save(reserva);
            if (hospedada) {
                quarto(antigoNumero).ifPresent(q -> {
                    q.setEmLimpeza(true);
                    q.setLimpezaDesde(agora());
                    q.setLimpezaReservaId(reserva.getId());
                    q.setLimpezaMarcadaPor(null);
                    q.setLimpezaConcluidaEm(null);
                    quartosRepo.save(q);
                });
                alertasRepo.save(new Alerta("governanca",
                        "Quarto " + antigoNumero + " aguardando limpeza — realocação da reserva "
                                + reserva.getId() + " (" + reserva.getHospedeNome() + ").",
                        agora()));
                alertasRepo.save(new Alerta("mensageiro",
                        "Ajudar o hóspede do quarto " + antigoNumero + " a levar as malas para o quarto "
                                + novoQuartoNumero + " (realocação).",
                        agora()));
            }
            String detalhe = "Realocação do quarto " + antigoNumero + " para o " + novoQuartoNumero
                    + (isentarDiferenca
                            ? " — diferença de diárias de " + brl(deltaDiarias) + " isenta ("
                            + (motivo == null || motivo.isBlank() ? "cortesia/manutenção" : motivo.trim()) + ")."
                            : diferencaAplicada.signum() > 0
                                    ? " — diárias " + brl(deltaDiarias) + "; diferença de " + brl(diferencaAplicada) + " na conta."
                                    : diferencaAplicada.signum() < 0
                                            ? " — diárias " + brl(deltaDiarias) + "; crédito de " + brl(diferencaAplicada.negate()) + " no extrato."
                                            : " — sem diferença na conta.");
            registrarAuditoria(usuario, cargo, "REALOCACAO", "reserva:" + reserva.getId(),
                    "Quarto " + antigoNumero, "Quarto " + novoQuartoNumero, detalhe);
            return reserva;
    
        } finally {
            destravar();
        }
    }

    /** Quartos livres e limpos que comportam a reserva (para a realocação). */
    public List<Map<String, Object>> realocacaoOpcoes(String id, String cargo, String setor) {
        if (!com.imperialpalace.auth.AuthService.podeRealocar(cargo, setor)) {
            throw new AcessoNegadoException("Só a Recepção e o Gerente Geral podem realocar hóspedes.");
        }
        Reserva reserva = buscarReservaOuErro(id);
        return listarQuartos().stream()
                .filter(q -> q.getNumero() != reserva.getQuartoNumero() && q.isVendavel())
                .filter(q -> !q.isEmManutencao() && !q.isEmLimpeza())
                .filter(q -> q.getCapacidade() >= reserva.getHospedes())
                .filter(q -> !quartoOcupado(q.getNumero(), reserva.getCheckin(), reserva.getCheckout(), reserva.getId()))
                .sorted(Comparator.comparing(Quarto::diariaEfetiva))
                .map(q -> {
                    Map<String, Object> linha = new LinkedHashMap<>();
                    linha.put("numero", q.getNumero());
                    linha.put("tipo", q.getTipo());
                    linha.put("nome", q.getNome());
                    linha.put("vista", q.getVista());
                    linha.put("capacidade", q.getCapacidade());
                    linha.put("diaria", q.diariaEfetiva());
                    return linha;
                }).toList();
    }

    // ---- notificações (sino) ----------------------------------------------

    public void notificar(String destinatario, String titulo, String mensagem, String tipo) {
        notificacoesRepo.save(new Notificacao(cortar(destinatario, 254), cortar(titulo, 200),
                cortar(mensagem, 2000), cortar(tipo, 40), agora()));
    }

    /**
     * Notificações da conta + gerais, mais recentes primeiro (teto 50).
     * A leitura de uma GERAL é por conta (NotificacaoLeitura): marcar
     * lida não apaga o sino dos outros. A flag lida devolvida já reflete
     * a leitura DESTE usuário.
     */
    public List<Notificacao> listarNotificacoes(String email) {
        String conta = email == null ? "" : email.trim().toLowerCase();
        List<Notificacao> lista = notificacoesRepo.findByDestinatarioInOrderByCriadoEmDesc(
                List.of("GERAL", conta), PageRequest.of(0, 50));
        if (notificacaoLeiturasRepo == null || conta.isBlank()) return lista;
        java.util.Set<Long> lidas = notificacaoLeiturasRepo.findByContaEmail(conta)
                .stream().map(l -> l.getNotificacaoId())
                .collect(java.util.stream.Collectors.toSet());
        // Cópias: mutar a entidade gerenciada vazaria a leitura de um
        // usuário para todos no flush da transação.
        return lista.stream().map(n -> {
            if (!"GERAL".equals(n.getDestinatario())) return n;
            Notificacao copia = new Notificacao(n.getDestinatario(), n.getTitulo(),
                    n.getMensagem(), n.getTipo(), n.getCriadoEm());
            copia.setId(n.getId());
            copia.setLida(lidas.contains(n.getId()));
            return copia;
        }).toList();
    }

    public long contarNaoLidas(String email) {
        String conta = email == null ? "" : email.trim().toLowerCase();
        long proprias = notificacoesRepo.countByDestinatarioAndLidaFalse(conta);
        long gerais = notificacoesRepo.countByDestinatarioAndLidaFalse("GERAL");
        if (notificacaoLeiturasRepo != null && !conta.isBlank() && gerais > 0) {
            long lidasGerais = notificacaoLeiturasRepo.findByContaEmail(conta).size();
            gerais = Math.max(0, gerais - lidasGerais);
        }
        return proprias + gerais;
    }

    /** Marca lidas SÓ as notificações deste usuário (gerais via leitura por conta). */
    public void marcarNotificacoesLidas(String email) {
        String conta = email == null ? "" : email.trim().toLowerCase();
        if (conta.isBlank()) return;
        for (Notificacao n : listarNotificacoes(conta)) {
            if (n.isLida()) continue;
            if ("GERAL".equals(n.getDestinatario())) {
                if (notificacaoLeiturasRepo != null
                        && !notificacaoLeiturasRepo.existsByContaEmailAndNotificacaoId(conta, n.getId())) {
                    notificacaoLeiturasRepo.save(
                            new com.imperialpalace.model.NotificacaoLeitura(conta, n.getId(), agora()));
                }
            } else {
                n.setLida(true);
                notificacoesRepo.save(n);
            }
        }
    }

    // ---- cartões salvos ----------------------------------------------------

    /** Guarda o cartão: só bandeira, últimos 4 dígitos, nome e validade. */
    public CartaoSalvo salvarCartao(String contaEmail, String numeroCartao, String nomeTitular, String validade) {
        travar();
        try {
            return salvarCartao(contaEmail, numeroCartao, nomeTitular, validade, null);
    
        } finally {
            destravar();
        }
    }

    /** Salva o cartão (só bandeira + últimos 4; o token Asaas, quando há, permite pagar sem redigitar). */
    public CartaoSalvo salvarCartao(String contaEmail, String numeroCartao, String nomeTitular,
                                    String validade, String tokenAsaas) {
        travar();
        try {
            String digitos = numeroCartao == null ? "" : numeroCartao.replaceAll("\\D", "");
            if (!DemoPaymentProvider.luhnValido(digitos)) {
                throw new IllegalArgumentException("Número do cartão inválido.");
            }
            validarDadosCartao(nomeTitular, validade, null);
            String ultimos4 = digitos.substring(digitos.length() - 4);
            String bandeira = bandeiraDoCartao(digitos);
            // Mesmo cartão já salvo: atualiza titular/validade/token e
            // devolve o existente (re-salvar com validade nova não pode
            // manter a validade antiga em silêncio).
            for (CartaoSalvo existente : cartoesRepo.findByContaEmailOrderByCriadoEmDesc(contaEmail)) {
                if (existente.getUltimos4().equals(ultimos4)
                        && existente.getBandeira().equals(bandeira)) {
                    if (nomeTitular != null && !nomeTitular.isBlank()) {
                        existente.setNomeTitular(nomeTitular.trim());
                    }
                    if (validade != null && !validade.isBlank()) {
                        existente.setValidade(validade.trim());
                    }
                    if (tokenAsaas != null && !tokenAsaas.isBlank()) {
                        existente.setTokenAsaas(tokenAsaas);
                    }
                    return cartoesRepo.save(existente);
                }
            }
            if (cartoesRepo.countByContaEmail(contaEmail) >= 10) {
                throw new IllegalStateException("Limite de 10 cartões salvos por conta.");
            }
            CartaoSalvo cartao = new CartaoSalvo(contaEmail, bandeira, ultimos4,
                    nomeTitular == null ? "" : nomeTitular.trim(),
                    validade == null ? "" : validade.trim(), agora());
            cartao.setTokenAsaas(tokenAsaas);
            CartaoSalvo salvo = cartoesRepo.save(cartao);
            registrarAuditoria(contaEmail, "Hóspede", "CARTAO_SALVO", "conta:" + contaEmail,
                    "", bandeira + " •••• " + ultimos4, "Cartão salvo na conta.");
            return salvo;
    
        } finally {
            destravar();
        }
    }

    /** Bandeira pelos prefixos reais (Elo, Mastercard 2, Hipercard...). */
    static String bandeiraDoCartao(String digitos) {
        if (digitos.startsWith("4011") || digitos.startsWith("4312")
                || digitos.startsWith("4389") || digitos.startsWith("4514")
                || digitos.startsWith("4576") || digitos.startsWith("5041")
                || digitos.startsWith("5066") || digitos.startsWith("5067")
                || digitos.startsWith("5090") || digitos.startsWith("6277")
                || digitos.startsWith("6362") || digitos.startsWith("6363")
                || digitos.startsWith("6500") || digitos.startsWith("6504")
                || digitos.startsWith("6505") || digitos.startsWith("6507")
                || digitos.startsWith("6509") || digitos.startsWith("6516")
                || digitos.startsWith("6550")) return "Elo";
        if (digitos.startsWith("606282") || digitos.startsWith("3841")) return "Hipercard";
        if (digitos.startsWith("4")) return "Visa";
        if (digitos.startsWith("5")) return "Mastercard";
        if (digitos.length() >= 4) {
            int prefixo4 = Integer.parseInt(digitos.substring(0, 4));
            if (prefixo4 >= 2221 && prefixo4 <= 2720) return "Mastercard";
        }
        if (digitos.startsWith("34") || digitos.startsWith("37")) return "Amex";
        if (digitos.startsWith("36") || digitos.startsWith("38")) return "Diners";
        if (digitos.startsWith("6011") || digitos.startsWith("65")) return "Discover";
        return "Cartão";
    }

    /** DTO público do cartão salvo: SEM token e SEM e-mail da conta. */
    public static Map<String, Object> cartaoView(CartaoSalvo c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("bandeira", c.getBandeira());
        m.put("ultimos4", c.getUltimos4());
        m.put("nomeTitular", c.getNomeTitular());
        m.put("validade", c.getValidade());
        m.put("criadoEm", c.getCriadoEm() == null ? "" : c.getCriadoEm().toString());
        return m;
    }

    public List<CartaoSalvo> listarCartoes(String contaEmail) {
        return cartoesRepo.findByContaEmailOrderByCriadoEmDesc(contaEmail);
    }

    public void removerCartao(long id, String contaEmail) {
        travar();
        try {
            CartaoSalvo cartao = cartoesRepo.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Cartão não encontrado."));
            if (!cartao.getContaEmail().equalsIgnoreCase(contaEmail)) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Este cartão não pertence a esta conta.");
            }
            cartoesRepo.delete(cartao);
            registrarAuditoria(contaEmail, "Hóspede", "CARTAO_REMOVIDO", "conta:" + contaEmail,
                    cartao.getBandeira() + " •••• " + cartao.getUltimos4(), "",
                    "Cartão removido da conta.");
    
        } finally {
            destravar();
        }
    }

    // ---- planos e clube (conta do hóspede) ---------------------------------

    /**
     * Troca de plano (§66, ordem do Fabiano em 17/12/2026): assinar ou
     * trocar ATIVA o plano na hora — Essencial (grátis) 10%, Plus 20% e
     * Premium 30% de desconto nas diárias das reservas seguintes. O
     * pagamento da mensalidade segue demonstrativo/simulado, como o resto
     * do site (sem cobrança real via Asaas por enquanto). Sem plano
     * (conta nova, ainda não ativou nenhum) não há desconto; pedir um
     * plano no corpo da reserva não dá desconto — vale só o plano atual
     * da conta. Cancelar/downgrade (plano vazio) volta ao Essencial.
     */
    public Conta trocarPlano(String contaEmail, String planoNome) {
        travar();
        try {
            Conta conta = contasRepo.findById(contaEmail)
                    .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
            if (conta.isEquipe()) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "Conta de equipe não assina plano de hóspede.");
            }
            if (com.imperialpalace.auth.AuthService.ehContaDemoEfemera(conta.getEmail())) {
                throw new com.imperialpalace.web.AcessoNegadoException(
                        "A conta de demonstração não assina plano. Crie sua conta para assinar.");
            }
            Plano plano;
            if (planoNome == null || planoNome.isBlank()) {
                plano = Plano.ESSENCIAL; // cancelar/downgrade: volta ao grátis
            } else {
                plano = Plano.de(planoNome);
                if (plano == null) {
                    throw new IllegalArgumentException(
                            "Plano inválido: escolha Essencial, Plus ou Premium.");
                }
            }
            String atual = conta.getPlano();
            if (plano.name().equals(atual) && conta.getPlanoPendente() == null) {
                return conta; // já é o plano ativo: nada a fazer
            }
            conta.setPlano(plano.name());
            conta.setPlanoPendente(null);
            conta.setPlanoPendenteDesde(null);
            Conta salva = contasRepo.save(conta);
            registrarAuditoria(contaEmail, "Hóspede", "PLANO_ATIVADO",
                    "conta:" + contaEmail, atual == null ? "Sem plano" : atual, plano.name(),
                    "Plano " + plano.getNome() + " ativo ("
                            + (plano.getMensalidade().signum() == 0
                                    ? "grátis" : brl(plano.getMensalidade()) + "/mês")
                            + "); desconto de "
                            + plano.getDesconto().multiply(new BigDecimal("100")).intValue()
                            + "% nas diárias das próximas reservas.");
            return salva;
    
        } finally {
            destravar();
        }
    }

    public Conta salvarPreferencias(String contaEmail, String preferenciasJson) {
        Conta conta = contasRepo.findById(contaEmail)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (preferenciasJson != null && preferenciasJson.length() > 4000) {
            throw new IllegalArgumentException("Preferências longas demais.");
        }
        if (preferenciasJson != null && !preferenciasJson.isBlank()) {
            try {
                if (!JSON.readTree(preferenciasJson).isObject()) {
                    throw new IllegalArgumentException("Preferências inválidas.");
                }
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("Preferências inválidas.");
            }
        }
        conta.setPreferenciasJson(preferenciasJson);
        return contasRepo.save(conta);
    }

    /** JSON de preferências da conta do hóspede (null se não houver conta). */
    public String preferenciasJsonDe(String contaEmail) {
        if (contaEmail == null) return null;
        return contasRepo.findById(contaEmail.trim().toLowerCase())
                .map(Conta::getPreferenciasJson).orElse(null);
    }

    public Conta salvarDataNascimento(String contaEmail, LocalDate dataNascimento) {
        Conta conta = contasRepo.findById(contaEmail)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        com.imperialpalace.auth.AuthService.validarMaioridade(dataNascimento);
        conta.setDataNascimento(dataNascimento);
        return contasRepo.save(conta);
    }

    /** Visão do Clube Imperial para o cartão dourado. */
    public Map<String, Object> clubeDe(String contaEmail) {
        Conta conta = contasRepo.findById(contaEmail)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        String nivel = ClubeImperial.nivel(conta.getPontosVitalicios());
        Map<String, Object> clube = new LinkedHashMap<>();
        clube.put("nome", conta.getNome());
        clube.put("nivel", nivel);
        clube.put("multiplicador", ClubeImperial.multiplicador(conta.getPontosVitalicios()).toString());
        clube.put("pontos", conta.getPontos());
        clube.put("pontosVitalicios", conta.getPontosVitalicios());
        clube.put("pontosParaProximoNivel", ClubeImperial.pontosParaProximoNivel(conta.getPontosVitalicios()));
        clube.put("aniversarioEsteMes", ClubeImperial.ehMesAniversario(conta.getDataNascimento(), hoje()));
        clube.put("dataNascimento", conta.getDataNascimento() == null ? "" : conta.getDataNascimento().toString());
        clube.put("plano", conta.getPlano());
        clube.put("planoPendente", conta.getPlanoPendente());
        return clube;
    }

    // ---- painel administrativo ---------------------------------------------

    /** Documento do painel de um cargo de liderança (6 abas), em JSON. */
    public String painelAdmin(String cargo) {
        String conteudo = paineisRepo.findById(cargo)
                .map(PainelDoc::getConteudo)
                .orElse(painelPadraoJson(cargo));
        // Documento salvo que é o seed de exemplo ganha o rótulo
        // demonstrativo (números inventados nunca como reais).
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = JSON.readValue(conteudo, Map.class);
            if (!Boolean.TRUE.equals(doc.get("demonstrativo"))
                    && conteudo.contains("R$ 1.284.500")) {
                doc.put("demonstrativo", true);
                doc.put("aviso", "Números de exemplo (demonstração) — edite no painel ou veja os KPIs reais.");
                return JSON.writeValueAsString(doc);
            }
        } catch (JsonProcessingException ignored) {
            // Devolve como está; a validação é na gravação.
        }
        return conteudo;
    }

    public void salvarPainelAdmin(String cargo, String conteudoJson) {
        if (!com.imperialpalace.auth.AuthService.ehLideranca(cargo)) {
            throw new IllegalStateException("Só os cargos de liderança têm painel administrativo.");
        }
        if (conteudoJson == null || conteudoJson.length() > 100_000) {
            throw new IllegalArgumentException("Conteúdo do painel inválido ou grande demais.");
        }
        try {
            if (!JSON.readTree(conteudoJson).isObject()) {
                throw new IllegalArgumentException("Conteúdo do painel inválido.");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Conteúdo do painel inválido.");
        }
        // Quem não vê o financeiro recebe o documento SEM receita/lucro
        // (semFinanceiro) e salva esse mesmo documento ao mexer em
        // estoque/escala: as chaves financeiras ausentes são PRESERVADAS
        // do documento guardado — nunca apagadas, e salvar o resto do
        // painel não pode ser recusado. Só é recusado quem tenta GRAVAR
        // um valor financeiro diferente do guardado.
        if (!com.imperialpalace.auth.AuthService.podeVerFinanceiro(cargo)) {
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> novo = JSON.readValue(conteudoJson, Map.class);
                @SuppressWarnings("unchecked")
                Map<String, Object> atual = JSON.readValue(painelAdmin(cargo), Map.class);
                for (String chave : List.of("receita", "despesas", "lucro", "financeiroMensal")) {
                    if (!novo.containsKey(chave) || novo.get(chave) == null) {
                        if (atual.containsKey(chave)) novo.put(chave, atual.get(chave));
                    } else if (!java.util.Objects.equals(novo.get(chave), atual.get(chave))) {
                        throw new com.imperialpalace.web.AcessoNegadoException(
                                "Só Proprietário, Gerente Geral e Gerente Financeiro podem mudar os números financeiros.");
                    }
                }
                Object indAtual = atual.get("indicadores");
                if (indAtual instanceof Map<?, ?> mAtual) {
                    Object indNovo = novo.get("indicadores");
                    @SuppressWarnings("unchecked")
                    Map<String, Object> mNovo = indNovo instanceof Map<?, ?>
                            ? new LinkedHashMap<>((Map<String, Object>) indNovo)
                            : new LinkedHashMap<>();
                    for (String chave : List.of("Receita", "Despesas", "Lucro",
                            "Diária média", "RevPAR")) {
                        if (!mNovo.containsKey(chave) || mNovo.get(chave) == null) {
                            if (mAtual.containsKey(chave)) mNovo.put(chave, mAtual.get(chave));
                        } else if (!java.util.Objects.equals(mNovo.get(chave), mAtual.get(chave))) {
                            throw new com.imperialpalace.web.AcessoNegadoException(
                                    "Só Proprietário, Gerente Geral e Gerente Financeiro podem mudar os números financeiros.");
                        }
                    }
                    novo.put("indicadores", mNovo);
                }
                conteudoJson = JSON.writeValueAsString(novo);
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("Conteúdo do painel inválido.");
            }
        }
        paineisRepo.save(new PainelDoc(cargo, conteudoJson, agora()));
    }

    // ---- equipe ----------------------------------------------------------

    public List<Alerta> listarAlertas() {
        return listarAlertas(0, 100);
    }

    public List<Alerta> listarAlertas(int pagina, int tamanho) {
        int tam = Math.max(1, Math.min(200, tamanho));
        return alertasRepo.findAllByOrderByQuandoDesc(PageRequest.of(Math.max(0, pagina), tam));
    }

    private Reserva buscarReservaOuErro(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Reserva não encontrada.");
        }
        verificarExpiracoes();
        return reservasRepo.findById(id.trim())
                .orElseThrow(() -> new IllegalArgumentException("Reserva " + id + " não encontrada."));
    }

    /**
     * Sugestão de quarto alternativo quando o escolhido está ocupado: mesma
     * categoria e mesmo andar primeiro (402 ocupado → 405, mesma Vista
     * Piscina no 4º andar), depois mesma categoria em outro andar, depois
     * qualquer quarto livre. -1 se o hotel estiver lotado no período.
     */
    private int sugerirAlternativo(Quarto quarto, LocalDate checkin, LocalDate checkout) {
        int andar = quarto.numero() / 100;
        return quartosRepo.findAll().stream()
                .filter(q -> q.numero() != quarto.numero() && q.isVendavel()
                        && !quartoOcupado(q.numero(), checkin, checkout, null))
                .sorted(Comparator
                        .comparing((Quarto q) -> !q.tipo().equals(quarto.tipo()))
                        .thenComparing(q -> q.numero() / 100 != andar)
                        .thenComparingInt(Quarto::numero))
                .mapToInt(Quarto::numero)
                .findFirst().orElse(-1);
    }

    /** Exceção com sugestão de quarto alternativo — o front mostra a sugestão, não um erro seco. */
    public static class QuartoOcupadoException extends IllegalStateException {
        private final int quarto;
        private final int alternativo;
        public QuartoOcupadoException(int quarto, int alternativo) {
            super("O quarto " + quarto + " já está ocupado nesse período."
                    + (alternativo > 0 ? " Que tal o quarto " + alternativo + "?" : ""));
            this.quarto = quarto;
            this.alternativo = alternativo;
        }
        public int getQuarto() { return quarto; }
        public int getAlternativo() { return alternativo; }
    }
}
