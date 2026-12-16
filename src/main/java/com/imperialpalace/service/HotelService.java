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

    public static final Duration TRAVA_MINUTOS = Duration.ofMinutes(15);
    public static final Duration PIX_MINUTOS = Duration.ofMinutes(30);
    /** Fuso do hotel — a chave só abre às 11h (horário de Brasília). */
    public static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    public static final LocalTime HORA_LIBERACAO_CHAVE = LocalTime.of(11, 0);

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
            Map.entry("Spa — massagem 50 min", new BigDecimal("180.00")));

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
        semear();
    }

    private Instant agora() { return Instant.now(clock); }
    private LocalDate hoje() { return LocalDate.now(clock.withZone(ZONA)); }
    private ZonedDateTime agoraLocal() { return ZonedDateTime.now(clock.withZone(ZONA)); }

    // ---- dados iniciais (só na primeira vez — depois ficam no banco) ----

    private void semear() {
        if (quartosRepo.count() == 0) {
            semearQuartos();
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
        }
    }

    private void semearQuartos() {
        // 24 quartos: andares 3, 4 e 5, 8 quartos por andar (x01–x08).
        // Tipos por final (como no site ao vivo — prints do Fabiano 2026-12-01,
        // 4º andar): x01 Quarto Deluxe (R$ 500), x02 Suíte Vista Piscina
        // (R$ 780), x03 Suíte Família (R$ 950), x04 Suíte Imperial (R$ 1.250),
        // x05 Suíte Vista Piscina (R$ 780), x06 Quarto Deluxe (R$ 500),
        // x07 Suíte Imperial (R$ 1.250), x08 Suíte Vista Piscina (R$ 780).
        // 402 e 405 são Suíte Vista Piscina (R$ 780) — o 405 é a alternativa do 402.
        // Nomes, descrições, capacidades e áreas são os do Sistema ao vivo
        // (SISTEMA-SPEC.md §7.5 / §8.6): títulos em PT, capacidades
        // 2/3/4/5 hóspedes e áreas 32/45/68/56 m². Fotos locais
        // (public/media) — sem Unsplash nem hotlink (spec §31.3).
        for (int andar : new int[]{3, 4, 5}) {
            int base = andar * 100;
            quartosRepo.save(new Quarto(base + 1, "Quarto Deluxe", "Quarto Deluxe",
                    "Varanda com vista para o jardim, banheira de imersão e café da manhã incluso.", "Jardim", 2, 32,
                    new BigDecimal("500.00"), "media/room-deluxe.jpg"));
            quartosRepo.save(new Quarto(base + 2, "Suíte Vista Piscina", "Suíte Vista Piscina",
                    "Varanda de frente para a piscina, sol da tarde e vista para o jardim.", "Piscina", 3, 45,
                    new BigDecimal("780.00"), "media/room-villa.jpg"));
            quartosRepo.save(new Quarto(base + 3, "Suíte Família", "Suíte Família",
                    "Dois ambientes, varanda ampla e espaço de sobra para toda a família.", "Jardim", 5, 56,
                    new BigDecimal("950.00"), "media/room-family.jpg"));
            quartosRepo.save(new Quarto(base + 4, "Suíte Imperial", "Suíte Imperial",
                    "Sala de estar, piscina privativa e o pôr do sol mais disputado do hotel.", "Piscina e mar", 4, 68,
                    new BigDecimal("1250.00"), "media/room-suite.jpg"));
            quartosRepo.save(new Quarto(base + 5, "Suíte Vista Piscina", "Suíte Vista Piscina",
                    "Varanda de frente para a piscina, sol da tarde e vista para o jardim.", "Piscina", 3, 45,
                    new BigDecimal("780.00"), "media/room-villa.jpg"));
            quartosRepo.save(new Quarto(base + 6, "Quarto Deluxe", "Quarto Deluxe",
                    "Varanda com vista para o jardim, banheira de imersão e café da manhã incluso.", "Jardim", 2, 32,
                    new BigDecimal("500.00"), "media/room-deluxe.jpg"));
            quartosRepo.save(new Quarto(base + 7, "Suíte Imperial", "Suíte Imperial",
                    "Sala de estar, piscina privativa e o pôr do sol mais disputado do hotel.", "Piscina e mar", 4, 68,
                    new BigDecimal("1250.00"), "media/room-suite.jpg"));
            quartosRepo.save(new Quarto(base + 8, "Suíte Vista Piscina", "Suíte Vista Piscina",
                    "Varanda de frente para a piscina, sol da tarde e vista para o jardim.", "Piscina", 3, 45,
                    new BigDecimal("780.00"), "media/room-villa.jpg"));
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
    public List<Map<String, Object>> mapaQuartos() {
        verificarExpiracoes();
        LocalDate dia = hoje();
        List<Reserva> ativas = reservasRepo.findAll().stream()
                .filter(r -> r.getStatus() == Reserva.Status.TRAVADA
                        || r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                        || r.getStatus() == Reserva.Status.PAGA)
                .toList();
        return listarQuartos().stream().map(q -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("numero", q.getNumero());
            linha.put("tipo", q.getTipo());
            linha.put("nome", q.getNome());
            linha.put("descricao", q.getDescricao());
            linha.put("vista", q.getVista());
            linha.put("capacidade", q.getCapacidade());
            linha.put("metragemM2", q.getMetragemM2());
            // Diária que vale: com o desconto manual aplicado (se houver).
            // A base vai junto para o front mostrar "de R$ X por R$ Y".
            linha.put("diaria", q.diariaEfetiva());
            linha.put("diariaBase", q.getDiaria());
            linha.put("descontoPercentual", q.getDescontoPercentual());
            linha.put("foto", q.getFoto());
            // Ciclo de limpeza: quarto em "Aguardando Limpeza" aparece
            // assim no mapa e fica bloqueado para novas reservas imediatas.
            linha.put("emLimpeza", q.isEmLimpeza());
            linha.put("limpezaDesde", q.getLimpezaDesde() == null ? "" : q.getLimpezaDesde().toString());
            // Manutenção (história 2): quarto interditado não aparece como
            // disponível e não aceita novas reservas.
            linha.put("emManutencao", q.isEmManutencao());
            linha.put("manutencaoMotivo", q.getManutencaoMotivo() == null ? "" : q.getManutencaoMotivo());
            Optional<Reserva> ocupacao = ativas.stream()
                    .filter(r -> r.getQuartoNumero() == q.getNumero()
                            && !dia.isBefore(r.getCheckin()) && dia.isBefore(r.getCheckout()))
                    .findFirst();
            linha.put("ocupado", ocupacao.isPresent());
            linha.put("ocupadoAte", ocupacao.map(r -> r.getCheckout().toString()).orElse(""));
            // Aviso que aparece abaixo do quarto ocupado no mapa.
            linha.put("avisoOcupado", ocupacao.isPresent() ? "Quarto ocupado no momento" : "");
            // Próxima reserva do quarto (selo "Reserva chega dd/mm" no mapa):
            // só uma reserva FUTURA de verdade (check-in depois de hoje).
            // A estadia atual não conta — o check-in dela já passou — e sem
            // reserva futura o selo não aparece. Se houver estadia atual e
            // uma futura, o selo mostra o check-in da futura.
            Optional<Reserva> futura = ativas.stream()
                    .filter(r -> r.getQuartoNumero() == q.getNumero()
                            && r.getCheckin().isAfter(dia))
                    .min(Comparator.comparing(Reserva::getCheckin));
            linha.put("reservaChega", futura.map(r -> r.getCheckin().toString()).orElse(""));
            linha.put("reservaAte", futura.map(r -> r.getCheckout().toString()).orElse(""));
            return linha;
        }).toList();
    }

    public boolean quartoOcupadoHoje(int numero) {
        verificarExpiracoes();
        LocalDate dia = hoje();
        return reservasRepo.findAll().stream()
                .filter(r -> r.getQuartoNumero() == numero)
                .filter(r -> r.getStatus() == Reserva.Status.TRAVADA
                        || r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                        || r.getStatus() == Reserva.Status.PAGA)
                .anyMatch(r -> !dia.isBefore(r.getCheckin()) && dia.isBefore(r.getCheckout()));
    }

    // ---- gestão de quartos (só o Gerente Geral cria quartos e muda diárias) ----

    public Quarto criarQuarto(String cargo, Quarto quarto) {
        if (!com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Só o Gerente Geral pode cadastrar um quarto novo.");
        }
        if (quartosRepo.existsById(quarto.getNumero())) {
            throw new IllegalStateException("O quarto " + quarto.getNumero() + " já existe.");
        }
        return quartosRepo.save(quarto);
    }

    public Quarto atualizarQuarto(String cargo, int numero, Quarto dados) {
        return atualizarQuarto(cargo, null, numero, dados);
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
        if (!com.imperialpalace.auth.AuthService.podeGerenciarQuartos(cargo)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Só Proprietário, Gerente Geral, Gerente de Operações e Gerente de Recepção podem editar quartos.");
        }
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
    }

    public Quarto aplicarDesconto(String cargo, int numero, int descontoPercentual) {
        return aplicarDesconto(cargo, null, numero, descontoPercentual);
    }

    /**
     * Desconto manual na diária (sem cupom): o Gerente Geral pode aplicar
     * de 0 a 30%; os outros cargos de liderança, no máximo 15% — acima
     * disso é 403. O preço com desconto reflete na hora no mapa e na
     * reserva (a diária guardada na reserva é a que valia na criação).
     * Gera registro de auditoria (história 3).
     */
    public Quarto aplicarDesconto(String cargo, String usuario, int numero, int descontoPercentual) {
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
    }

    public void removerQuarto(String cargo, int numero) {
        if (!com.imperialpalace.auth.AuthService.podeGerenciarQuartos(cargo)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Só Proprietário, Gerente Geral, Gerente de Operações e Gerente de Recepção podem remover quartos.");
        }
        if (quartoOcupadoHoje(numero)) {
            throw new IllegalStateException("O quarto " + numero + " está ocupado — não pode ser removido agora.");
        }
        quartosRepo.deleteById(numero);
    }

    // ---- reservas -------------------------------------------------------

    /** Reserva simples (demonstração, sem login): sem plano, sem pontos. */
    public Reserva criarReserva(int quartoNumero, String hospedeNome,
                                LocalDate checkin, LocalDate checkout) {
        return criarReserva(quartoNumero, hospedeNome, checkin, checkout, null, null, 0);
    }

    /**
     * Reserva com conta, plano e pontos. O desconto do plano é calculado nas
     * diárias; 1.000 pontos do Clube Imperial valem R$ 50 de desconto
     * (combinável com o plano). Os pontos só são debitados no pagamento.
     */
    public Reserva criarReserva(int quartoNumero, String hospedeNome,
                                LocalDate checkin, LocalDate checkout,
                                String contaEmail, String planoNome, long pontosUsados) {
        return criarReserva(quartoNumero, hospedeNome, checkin, checkout,
                contaEmail, planoNome, pontosUsados, 2, false, false, false);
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
        return criarReserva(quartoNumero, hospedeNome, checkin, checkout,
                contaEmail, planoNome, pontosUsados, hospedes, adicionalSpa,
                adicionalTransfer, adicionalCafe, null);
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
        Quarto quarto = quarto(quartoNumero)
                .orElseThrow(() -> new IllegalArgumentException("Quarto " + quartoNumero + " não existe."));
        if (hospedeNome == null || hospedeNome.isBlank()) {
            throw new IllegalArgumentException("Informe o nome do hóspede.");
        }
        if (checkin == null || checkout == null || !checkout.isAfter(checkin)) {
            throw new IllegalArgumentException("Check-out precisa ser depois do check-in.");
        }
        int qtdHospedes = hospedes <= 0 ? 2 : hospedes;
        if (qtdHospedes > quarto.getCapacidade()) {
            throw new IllegalArgumentException("O quarto " + quartoNumero + " é para até "
                    + quarto.getCapacidade() + " hóspedes.");
        }
        Plano plano = Plano.de(planoNome);
        Conta conta = contaEmail == null ? null : contasRepo.findById(contaEmail.trim().toLowerCase()).orElse(null);
        if (plano == null && conta != null) {
            // Sem plano informado: vale o plano da conta (que pode ser nenhum).
            plano = Plano.de(conta.getPlano());
        }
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
        if (quarto.isEmManutencao()) {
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
        reserva.setTravaExpiraEm(agora().plus(TRAVA_MINUTOS));
        return reservasRepo.save(reserva);
    }

    /**
     * Guarda o documento informado na conversa com a assistente na reserva,
     * para o check-in online já vir preenchido. O documento já vem validado
     * (CpfValidator) por quem chamou.
     */
    public Reserva anexarDocumento(Reserva reserva, String documento, String documentoTipo) {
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
        if (checkin == null || checkout == null || !checkout.isAfter(checkin)) {
            throw new IllegalArgumentException("Check-out precisa ser depois do check-in.");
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
        int taxa = total == 0 ? 0 : (int) Math.round(ocupados * 100.0 / total);
        long ativas = reservasRepo.findAll().stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA).count();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalQuartos", total);
        out.put("ocupados", (int) ocupados);
        out.put("livres", total - (int) ocupados);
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
        String p = periodo == null ? "hoje" : periodo;
        LocalDate fim = hoje();
        LocalDate inicio = switch (p) {
            case "7dias" -> fim.minusDays(6);
            case "mes" -> fim.withDayOfMonth(1);
            default -> fim;
        };
        long dias = ChronoUnit.DAYS.between(inicio, fim) + 1;
        int totalQuartos = listarQuartos().size();
        long diariasPossiveis = (long) totalQuartos * dias;
        List<Reserva> todas = reservasRepo.findAll();
        long diariasOcupadas = 0;
        for (Reserva r : todas) {
            if (r.getStatus() != Reserva.Status.PAGA && r.getStatus() != Reserva.Status.CONCLUIDA) continue;
            LocalDate ini = r.getCheckin().isBefore(inicio) ? inicio : r.getCheckin();
            LocalDate fimR = r.getCheckout().isAfter(fim.plusDays(1)) ? fim.plusDays(1) : r.getCheckout();
            long d = ChronoUnit.DAYS.between(ini, fimR);
            if (d > 0) diariasOcupadas += d;
        }
        int taxa = diariasPossiveis == 0 ? 0
                : (int) Math.round(diariasOcupadas * 100.0 / diariasPossiveis);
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
        LocalDate dia = aPartirDe == null ? hoje() : aPartirDe;
        verificarExpiracoes();
        List<Reserva> ativas = reservasRepo.findAll().stream()
                .filter(r -> r.getQuartoNumero() == numero)
                .filter(r -> r.getStatus() == Reserva.Status.TRAVADA
                        || r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                        || r.getStatus() == Reserva.Status.PAGA)
                .filter(r -> r.getCheckout().isAfter(dia))
                .sorted(Comparator.comparing(Reserva::getCheckin))
                .toList();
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
        // Quarto em manutenção: sem data de liberação conhecida — a
        // manutenção só termina quando a equipe encerrar (e o quarto vai
        // para "Aguardando Limpeza" antes de voltar à venda).
        if (quarto.isEmManutencao()) {
            return new ProximaLivre(numero, false, null, quarto.diariaEfetiva(), ocupadoAte, true);
        }
        return new ProximaLivre(numero, livreAgora, livreAgora ? null : cursor,
                quarto.diariaEfetiva(), ocupadoAte, false);
    }

    /**
     * Quartos livres num período, com preço — a assistente usa para
     * "quartos livres para 03/12 a 05/12" (mesma regra da criação).
     */
    public List<Map<String, Object>> quartosLivres(LocalDate checkin, LocalDate checkout) {
        if (checkin == null || checkout == null || !checkout.isAfter(checkin)) {
            throw new IllegalArgumentException("Check-out precisa ser depois do check-in.");
        }
        verificarExpiracoes();
        return listarQuartos().stream()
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
     * Papéis da equipe (32 cargos): login, cargo e setor. A assistente usa
     * para responder "quantos funcionários" e para entrar como um cargo
     * (login de demonstração). Os logins são os mesmos de docs/ACESSOS.md.
     */
    public List<Map<String, Object>> papeisEquipe() {
        return contasRepo.findAll().stream()
                .filter(Conta::isEquipe)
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
        verificarExpiracoes();
        return reservasRepo.findAll().stream()
                .sorted(Comparator.comparing(Reserva::getCriadoEm)).toList();
    }

    public List<Reserva> minhasReservas(String contaEmail) {
        verificarExpiracoes();
        return reservasRepo.findByContaEmailOrderByCriadoEmDesc(contaEmail);
    }

    /** O quarto está ocupado nesse período por outra reserva ativa (travada, aguardando PIX ou paga)?
     *  Um quarto em "Aguardando Limpeza" também bloqueia — mas só reservas
     *  com check-in para hoje (imediatas): uma reserva futura continua
     *  valendo, porque a limpeza é feita no mesmo dia do check-out.
     *  Um quarto "Em Manutenção" bloqueia qualquer reserva, em qualquer
     *  período, até a manutenção ser encerrada. */
    private boolean quartoOcupado(int quartoNumero, LocalDate checkin, LocalDate checkout, String ignorarId) {
        if (quarto(quartoNumero).map(Quarto::isEmManutencao).orElse(false)) return true;
        if (checkin != null && !checkin.isAfter(hoje())) {
            boolean emLimpeza = quarto(quartoNumero).map(Quarto::isEmLimpeza).orElse(false);
            if (emLimpeza) return true;
        }
        return reservasRepo.findAll().stream()
                .filter(r -> r.getQuartoNumero() == quartoNumero)
                .filter(r -> !r.getId().equals(ignorarId))
                .filter(r -> r.getStatus() == Reserva.Status.TRAVADA
                        || r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                        || r.getStatus() == Reserva.Status.PAGA)
                .anyMatch(r -> checkin.isBefore(r.getCheckout()) && checkout.isAfter(r.getCheckin()));
    }

    /** Expiração automática: trava de 15 min e PIX de 30 min cancelam sozinhos e liberam o quarto. */
    public void verificarExpiracoes() {
        verificarExpiracoes(agora());
    }

    public void verificarExpiracoes(Instant agora) {
        List<Reserva> todas = reservasRepo.findAll();
        for (Reserva r : todas) {
            if (r.getStatus() == Reserva.Status.TRAVADA
                    && r.getTravaExpiraEm() != null && agora.isAfter(r.getTravaExpiraEm())) {
                r.setStatus(Reserva.Status.CANCELADA);
                r.setMotivoBloqueio("Trava de 15 minutos expirou sem pagamento. Quarto liberado.");
                reservasRepo.save(r);
            }
            if (r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                    && r.getPixExpiraEm() != null && agora.isAfter(r.getPixExpiraEm())) {
                cancelarPagamentoExternoSeHouver(r);
                r.setStatus(Reserva.Status.CANCELADA);
                r.setMotivoBloqueio("PIX não pago em 30 minutos. Reserva cancelada e quarto liberado.");
                reservasRepo.save(r);
            }
        }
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
        a.setUsuario(usuario == null || usuario.isBlank() ? "sistema" : usuario);
        a.setCargo(cargo == null || cargo.isBlank() ? "Sistema" : cargo);
        a.setAcao(acao);
        a.setEntidade(entidade);
        a.setValorAnterior(valorAnterior == null ? "" : valorAnterior);
        a.setValorNovo(valorNovo == null ? "" : valorNovo);
        a.setDetalhes(detalhes == null ? "" : detalhes);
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
        boolean recente = alertasRepo.findByParaOrderByQuandoDesc("recepcao").stream()
                .anyMatch(a -> mensagem.equals(a.getMensagem())
                        && a.getQuando() != null && a.getQuando().isAfter(limite));
        if (!recente) {
            alertasRepo.save(new Alerta("recepcao", mensagem, agora()));
        }
    }

    /** Log de auditoria completo, do mais recente para o mais antigo. */
    public List<Auditoria> listarAuditoria() {
        return auditoriasRepo.findAllByOrderByQuandoDesc();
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
        String modo = "PERCENTUAL".equalsIgnoreCase(modoMulta) ? "PERCENTUAL" : "DIARIA";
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
        // Horas até o check-in (início do dia da chegada, horário de Brasília).
        ZonedDateTime checkinInicio = reserva.getCheckin().atStartOfDay(ZONA);
        long horas = Duration.between(momento.atZone(ZONA), checkinInicio).toHours();
        boolean gratuita = horas >= p.getJanelaGratuitaHoras();
        BigDecimal multa = BigDecimal.ZERO;
        if (!gratuita && pago.signum() > 0) {
            if ("PERCENTUAL".equals(p.getModoMulta())) {
                multa = pago.multiply(p.getPercentualMulta())
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            } else {
                multa = reserva.getDiaria() == null ? BigDecimal.ZERO : reserva.getDiaria();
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
            return liquido;
        }
        try {
            return pagamento.reembolsar(reserva.getPagamentoExternoId(), liquido) ? liquido : BigDecimal.ZERO;
        } catch (Exception ignored) {
            return BigDecimal.ZERO;
        }
    }

    /** Cancela uma reserva. Se o check-in já tinha creditado pontos, eles são estornados. */
    public Reserva cancelarReserva(String id) {
        return cancelarReserva(id, null, null);
    }

    /**
     * Cancela uma reserva com a política de cancelamento (história 1):
     * dentro da janela gratuita, multa R$ 0,00; dentro da janela de
     * penalidade, multa de 1 diária (ou o percentual configurado) sobre o
     * valor pago, e o líquido é devolvido/registrado. Libera o quarto
     * imediatamente e gera registro de auditoria.
     */
    public Reserva cancelarReserva(String id, String usuario, String cargo) {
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
        cancelarPagamentoExternoSeHouver(reserva);
        BigDecimal reembolsado = tentarReembolso(reserva, prev.valorLiquido());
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
    }

    /**
     * Cancelamento por autoatendimento (hóspede, em "Minha estadia" ou na
     * consulta por código + e-mail): só enquanto o check-in NÃO foi feito.
     * Depois do check-in, só a Recepção cancela ("fale com a Recepção").
     */
    public Reserva cancelarReservaAutoatendimento(String id) {
        return cancelarReservaAutoatendimento(id, null, null);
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
                    : (reserva.getDiaria() == null ? BigDecimal.ZERO : reserva.getDiaria());
            if (multa.compareTo(pago) > 0) multa = pago;
        }
        BigDecimal liquido = pago.subtract(multa).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal reembolsado = tentarReembolso(reserva, liquido);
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
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Só é possível alterar as datas após o pagamento da reserva.");
        }
        if (reserva.isCheckinFeito()) {
            throw new IllegalStateException(
                    "O check-in já foi feito — para alterar as datas, fale com a Recepção.");
        }
        if (novoCheckin == null || novoCheckout == null || !novoCheckout.isAfter(novoCheckin)) {
            throw new IllegalArgumentException("O novo check-out precisa ser depois do novo check-in.");
        }
        if (novoCheckin.isBefore(hoje())) {
            throw new IllegalArgumentException("A nova data de check-in não pode ser no passado.");
        }
        int quartoAlvo = aceitarTrocaPara != null ? aceitarTrocaPara : reserva.getQuartoNumero();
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
        if (aceitarTrocaPara != null && aceitarTrocaPara != reserva.getQuartoNumero()) {
            int antigo = reserva.getQuartoNumero();
            reserva.setQuartoNumero(aceitarTrocaPara);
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
        reservasRepo.save(reserva);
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

    public Reserva pagarCartao(String id, String numeroCartao, int parcelas) {
        return pagarCartao(id, numeroCartao, parcelas, null);
    }

    /** Paga com cartão. Se salvarCartao=true, guarda o cartão (só bandeira + últimos 4). */
    public Reserva pagarCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao) {
        return pagarCartao(id, numeroCartao, parcelas, salvarCartao, null, null, null, null);
    }

    /**
     * Paga com cartão, com os dados completos (nome, validade e CVV — só
     * vivem na memória da requisição; o Asaas tokeniza no servidor).
     * `remoteIp` é o IP do dispositivo do pagador (o Asaas exige).
     */
    public Reserva pagarCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao,
                               String nomeTitular, String validade, String cvv, String remoteIp) {
        Reserva reserva = buscarReservaOuErro(id);
        if (reserva.getStatus() == Reserva.Status.CANCELADA
                || reserva.getStatus() == Reserva.Status.CONCLUIDA) {
            throw new IllegalStateException("Reserva " + reserva.getStatus() + " — não é possível pagar.");
        }
        // Reserva já paga com diferença pendente (alteração de datas para um
        // período mais caro): cobra só a diferença, sem gerar nova chave.
        if (reserva.getStatus() == Reserva.Status.PAGA
                && reserva.getDiferencaPendente() != null
                && reserva.getDiferencaPendente().signum() > 0) {
            return pagarDiferencaCartao(id, numeroCartao, parcelas, salvarCartao,
                    nomeTitular, validade, cvv, remoteIp);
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
                pagamento.cobrarCartaoDados(id, reserva.totalAPagar(), dados,
                        pagadorDe(reserva, remoteIp), Math.max(1, parcelas));
        if (!resultado.aprovado()) {
            // Trava de calote: cartão recusado bloqueia check-in e chave digital.
            reserva.setStatus(Reserva.Status.CHECKIN_BLOQUEADO);
            reserva.setMotivoBloqueio(resultado.motivo());
            return reservasRepo.save(reserva);
        }
        guardarClienteExterno(reserva, resultado);
        if (Boolean.TRUE.equals(salvarCartao) && reserva.getContaEmail() != null) {
            salvarCartao(reserva.getContaEmail(), numeroCartao, dados.titular(),
                    validade, resultado.cartaoToken());
        }
        liberarPagamento(reserva, "Cartão •••• " + ultimos4 + " em " + Math.max(1, parcelas) + "x");
        return reserva;
    }

    /** Paga com um cartão já salvo na conta (só bandeira + últimos 4 vão para o provedor). */
    public Reserva pagarComCartaoSalvo(String id, long cartaoId, int parcelas) {
        Reserva reserva = buscarReservaOuErro(id);
        if (reserva.getStatus() == Reserva.Status.PAGA
                && reserva.getDiferencaPendente() != null
                && reserva.getDiferencaPendente().signum() > 0) {
            return pagarDiferencaCartaoSalvo(id, cartaoId, parcelas);
        }
        CartaoSalvo cartao = cartoesRepo.findById(cartaoId)
                .orElseThrow(() -> new IllegalArgumentException("Cartão salvo não encontrado."));
        if (reserva.getContaEmail() == null || !reserva.getContaEmail().equals(cartao.getContaEmail())) {
            throw new IllegalStateException("Este cartão não pertence a esta reserva.");
        }
        PaymentProvider.PaymentResult resultado;
        if (cartao.getTokenAsaas() != null && !cartao.getTokenAsaas().isBlank()) {
            // Asaas: cobra com o token guardado, sem os dados do cartão.
            resultado = pagamento.cobrarCartaoToken(id, reserva.totalAPagar(), cartao.getTokenAsaas(),
                    pagadorDe(reserva, null), Math.max(1, parcelas));
        } else {
            if ("ASAAS".equals(pagamento.nome())) {
                throw new IllegalStateException(
                        "Este cartão salvo não tem token Asaas — digite o número do cartão para pagar.");
            }
            resultado = pagamento.cobrarCartao(id, reserva.totalAPagar(),
                    cartao.getUltimos4(), Math.max(1, parcelas));
        }
        if (!resultado.aprovado()) {
            reserva.setStatus(Reserva.Status.CHECKIN_BLOQUEADO);
            reserva.setMotivoBloqueio(resultado.motivo());
            return reservasRepo.save(reserva);
        }
        guardarClienteExterno(reserva, resultado);
        liberarPagamento(reserva, cartao.getBandeira() + " •••• " + cartao.getUltimos4()
                + " em " + Math.max(1, parcelas) + "x");
        return reserva;
    }

    public Reserva gerarPix(String id) {
        Reserva reserva = buscarReservaOuErro(id);
        if (reserva.getStatus() == Reserva.Status.CANCELADA
                || reserva.getStatus() == Reserva.Status.CONCLUIDA) {
            throw new IllegalStateException("Reserva " + reserva.getStatus() + " — não é possível gerar PIX.");
        }
        if (reserva.getStatus() == Reserva.Status.PAGA
                && reserva.getDiferencaPendente() != null
                && reserva.getDiferencaPendente().signum() > 0) {
            return gerarPixDiferenca(id);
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
    }

    /** Demonstração: simula a confirmação do PIX (no modo real, quem confirma é o polling/webhook). */
    public Reserva simularPixPago(String id) {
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
    }

    // ---- pagamento da diferença (alteração de datas para período mais caro) ----

    /** Paga só a diferença com cartão (reserva já PAGA: não gera nova chave). */
    public Reserva pagarDiferencaCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao) {
        return pagarDiferencaCartao(id, numeroCartao, parcelas, salvarCartao, null, null, null, null);
    }

    /** Paga só a diferença com cartão, com os dados completos (Asaas tokeniza no servidor). */
    public Reserva pagarDiferencaCartao(String id, String numeroCartao, int parcelas, Boolean salvarCartao,
                                       String nomeTitular, String validade, String cvv, String remoteIp) {
        Reserva reserva = buscarReservaOuErro(id);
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
                        pagadorDe(reserva, remoteIp), Math.max(1, parcelas));
        if (!resultado.aprovado()) {
            throw new IllegalStateException("Pagamento da diferença recusado: " + resultado.motivo());
        }
        guardarClienteExterno(reserva, resultado);
        if (Boolean.TRUE.equals(salvarCartao) && reserva.getContaEmail() != null) {
            salvarCartao(reserva.getContaEmail(), numeroCartao, dados.titular(),
                    validade, resultado.cartaoToken());
        }
        quitarDiferenca(reserva, "Cartão •••• " + ultimos4 + " em " + Math.max(1, parcelas) + "x");
        return reserva;
    }

    /** Paga só a diferença com um cartão já salvo na conta. */
    public Reserva pagarDiferencaCartaoSalvo(String id, long cartaoId, int parcelas) {
        Reserva reserva = buscarReservaOuErro(id);
        BigDecimal diferenca = reserva.getDiferencaPendente() == null
                ? BigDecimal.ZERO : reserva.getDiferencaPendente();
        if (diferenca.signum() <= 0) {
            throw new IllegalStateException("Não há diferença a pagar nesta reserva.");
        }
        CartaoSalvo cartao = cartoesRepo.findById(cartaoId)
                .orElseThrow(() -> new IllegalArgumentException("Cartão salvo não encontrado."));
        if (reserva.getContaEmail() == null || !reserva.getContaEmail().equals(cartao.getContaEmail())) {
            throw new IllegalStateException("Este cartão não pertence a esta reserva.");
        }
        PaymentProvider.PaymentResult resultado;
        if (cartao.getTokenAsaas() != null && !cartao.getTokenAsaas().isBlank()) {
            resultado = pagamento.cobrarCartaoToken(id, diferenca, cartao.getTokenAsaas(),
                    pagadorDe(reserva, null), Math.max(1, parcelas));
        } else {
            if ("ASAAS".equals(pagamento.nome())) {
                throw new IllegalStateException(
                        "Este cartão salvo não tem token Asaas — digite o número do cartão para pagar.");
            }
            resultado = pagamento.cobrarCartao(id, diferenca, cartao.getUltimos4(), Math.max(1, parcelas));
        }
        if (!resultado.aprovado()) {
            throw new IllegalStateException("Pagamento da diferença recusado: " + resultado.motivo());
        }
        guardarClienteExterno(reserva, resultado);
        quitarDiferenca(reserva, cartao.getBandeira() + " •••• " + cartao.getUltimos4()
                + " em " + Math.max(1, parcelas) + "x");
        return reserva;
    }

    /** Gera o PIX só da diferença (30 min; a reserva continua PAGA). */
    public Reserva gerarPixDiferenca(String id) {
        Reserva reserva = buscarReservaOuErro(id);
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
    }

    /** Demonstração: confirma o PIX da diferença (no modo real, pelo polling/webhook). */
    public Reserva simularPixDiferencaPago(String id) {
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
    }

    /** Quita a diferença da alteração de datas: soma ao valor pago, sem gerar nova chave. */
    private void quitarDiferenca(Reserva reserva, String meio) {
        BigDecimal diferenca = reserva.getDiferencaPendente();
        reserva.setValorPago((reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago())
                .add(diferenca));
        reserva.setDiferencaPendente(BigDecimal.ZERO);
        reserva.setCreditoAlteracao(BigDecimal.ZERO);
        reserva.setPagoCom((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ")
                + "Diferença " + brl(diferenca) + " (" + meio + ")");
        reservasRepo.save(reserva);
        if (reserva.getContaEmail() != null) {
            notificar(reserva.getContaEmail(), "Diferença paga",
                    "A diferença de " + brl(diferenca) + " da alteração de datas do quarto "
                            + reserva.getQuartoNumero() + " foi paga.", "estadia");
        }
    }

    /** Webhook do Mercado Pago (modo real): confirma o pagamento pelo external_reference. */
    public Reserva confirmarPagamentoWebhook(String reservaId) {
        Reserva reserva = buscarReservaOuErro(reservaId);
        if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX
                || reserva.getStatus() == Reserva.Status.TRAVADA) {
            liberarPagamento(reserva, "Mercado Pago (webhook)");
        }
        return reserva;
    }

    /**
     * Consulta o status de um pagamento real (Asaas) e confirma na hora,
     * se já foi pago. É o polling que o site usa enquanto não tem URL
     * pública para o webhook: a aba PIX chama
     * GET /api/reservas/{id}/status-pagamento a cada 15 s. No modo
     * demonstração (sem cobrança externa) só devolve o estado atual.
     */
    public Map<String, Object> consultarStatusPagamento(String id) {
        Reserva reserva = buscarReservaOuErro(id);
        verificarExpiracoes();
        reserva = buscarReservaOuErro(id);
        boolean pago = false;
        if (reserva.getStatus() == Reserva.Status.AGUARDANDO_PIX
                && reserva.getPagamentoExternoId() != null) {
            String st = pagamento.consultarStatusPagamento(reserva.getPagamentoExternoId());
            if ("RECEIVED".equals(st) || "CONFIRMED".equals(st)) {
                liberarPagamento(reserva, "PIX (Asaas)");
                pago = true;
            }
        } else if (reserva.isPago() && reserva.getPixDiferencaExternoId() != null
                && reserva.getDiferencaPendente() != null
                && reserva.getDiferencaPendente().signum() > 0) {
            String st = pagamento.consultarStatusPagamento(reserva.getPixDiferencaExternoId());
            if ("RECEIVED".equals(st) || "CONFIRMED".equals(st)) {
                reserva.setPixDiferencaCopiaCola(null);
                reserva.setPixDiferencaExpiraEm(null);
                reserva.setPixDiferencaQrCodeImagem(null);
                reserva.setPixDiferencaExternoId(null);
                quitarDiferenca(reserva, "PIX (Asaas)");
                pago = true;
            }
        } else if (reserva.isPago() && reserva.getPagamentoSaldoExternoId() != null
                && reserva.saldoRestante().signum() > 0) {
            String st = pagamento.consultarStatusPagamento(reserva.getPagamentoSaldoExternoId());
            if ("RECEIVED".equals(st) || "CONFIRMED".equals(st)) {
                confirmarSaldoPix(reserva);
                pago = true;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", reserva.getId());
        out.put("status", reserva.getStatus().name());
        out.put("pago", pago);
        out.put("saldoRestante", reserva.saldoRestante());
        out.put("pixExpiraEm", reserva.getPixExpiraEm() == null ? "" : reserva.getPixExpiraEm().toString());
        return out;
    }

    /**
     * Webhook do Asaas (POST /api/asaas/webhook): confirma o pagamento pelo
     * id da cobrança ("pay_..."). Devolve true quando achou a reserva.
     */
    public boolean confirmarPagamentoAsaas(String pagamentoExternoId) {
        if (pagamentoExternoId == null || pagamentoExternoId.isBlank()) return false;
        Optional<Reserva> porPrincipal = reservasRepo.findByPagamentoExternoId(pagamentoExternoId);
        if (porPrincipal.isPresent()) {
            Reserva r = porPrincipal.get();
            if (r.getStatus() == Reserva.Status.AGUARDANDO_PIX
                    || r.getStatus() == Reserva.Status.TRAVADA) {
                liberarPagamento(r, "PIX (Asaas)");
            }
            return true;
        }
        Optional<Reserva> porDiferenca = reservasRepo.findByPixDiferencaExternoId(pagamentoExternoId);
        if (porDiferenca.isPresent()) {
            Reserva r = porDiferenca.get();
            if (r.getDiferencaPendente() != null && r.getDiferencaPendente().signum() > 0) {
                r.setPixDiferencaCopiaCola(null);
                r.setPixDiferencaExpiraEm(null);
                r.setPixDiferencaQrCodeImagem(null);
                r.setPixDiferencaExternoId(null);
                quitarDiferenca(r, "PIX (Asaas)");
            }
            return true;
        }
        Optional<Reserva> porSaldo = reservasRepo.findByPagamentoSaldoExternoId(pagamentoExternoId);
        if (porSaldo.isPresent()) {
            Reserva r = porSaldo.get();
            if (r.saldoRestante().signum() > 0) confirmarSaldoPix(r);
            return true;
        }
        return false;
    }

    /** Confirma o PIX do saldo (quitar saldo / check-out): soma ao valor pago, sem nova chave. */
    private void confirmarSaldoPix(Reserva reserva) {
        BigDecimal saldo = reserva.saldoRestante();
        reserva.setValorPago((reserva.getValorPago() == null ? BigDecimal.ZERO : reserva.getValorPago())
                .add(saldo));
        reserva.setPagoCom((reserva.getPagoCom() == null ? "" : reserva.getPagoCom() + " + ") + "PIX (Asaas)");
        reserva.setPixCopiaCola(null);
        reserva.setPixQrCodeImagem(null);
        reserva.setPixExpiraEm(null);
        reserva.setPagamentoSaldoExternoId(null);
        reservasRepo.save(reserva);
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

    /** Cancela no provedor as cobranças pendentes da reserva (best-effort, nunca quebra o cancelamento). */
    private void cancelarPagamentoExternoSeHouver(Reserva reserva) {
        for (String externoId : new String[]{reserva.getPagamentoExternoId(),
                reserva.getPixDiferencaExternoId(), reserva.getPagamentoSaldoExternoId()}) {
            if (externoId != null && !externoId.isBlank()) {
                try {
                    pagamento.cancelarPagamento(externoId);
                } catch (Exception ignored) {
                    // Best-effort: o cancelamento da reserva não pode falhar por isso.
                }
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
        reserva.setStatus(Reserva.Status.PAGA);
        reserva.setPagoCom(meio);
        reserva.setMotivoBloqueio(null);
        reserva.setValorPago(reserva.totalAPagar());
        reserva.setChaveDigital("IP-" + reserva.getQuartoNumero() + "-"
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        reserva.setChaveLiberada(false);
        // Uso do cupom: contabilizado UMA vez, no pagamento (não na criação).
        contabilizarUsoCupom(reserva);
        // Pontos usados no desconto são debitados agora (não na criação).
        if (reserva.getPontosUsados() > 0 && reserva.getContaEmail() != null) {
            contasRepo.findById(reserva.getContaEmail()).ifPresent(conta -> {
                conta.setPontos(Math.max(0, conta.getPontos() - reserva.getPontosUsados()));
                contasRepo.save(conta);
            });
        }
        reservasRepo.save(reserva);
        criarTarefasAdicionais(reserva);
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
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Check-in online só depois do pagamento confirmado.");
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
        if (nomeCompleto == null || nomeCompleto.isBlank()) {
            throw new IllegalArgumentException("Informe o nome completo.");
        }
        if (!CpfValidator.documentoValido(documento, documentoTipo)) {
            if ("PASSAPORTE".equalsIgnoreCase(documentoTipo)) {
                throw new IllegalArgumentException("Passaporte inválido — informe de 6 a 20 caracteres alfanuméricos.");
            }
            throw new IllegalArgumentException("CPF inválido — confira os 11 dígitos (ex.: 529.982.247-25).");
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
                pontosGanhos = ClubeImperial.pontosPorValor(reserva.getValorPago(), mult);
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
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("A chave digital só é liberada após a confirmação do pagamento.");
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
    }

    /** Check-in na recepção: valida o pagamento e a data, e marca a
     *  reserva como hospedada (check-in de recepção). Trava de data igual
     *  à do check-in online: antes do dia da chegada, a recepção também
     *  não consegue fazer o check-in. Não credita pontos do Clube
     *  Imperial nem libera a chave — isso continua sendo do check-in
     *  online, que o hóspede ainda pode fazer depois (a chave só abre
     *  com o check-in online feito). */
    public Reserva checkin(String id) {
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Check-in bloqueado: "
                    + (reserva.getMotivoBloqueio() != null ? reserva.getMotivoBloqueio()
                    : "pagamento ainda não confirmado. Regularize pelo app ou na recepção."));
        }
        if (hoje().isBefore(reserva.getCheckin())) {
            throw new IllegalStateException("O check-in só abre no dia da chegada ("
                    + dataBr(reserva.getCheckin()) + "). A chegada desta reserva é "
                    + dataBr(reserva.getCheckin()) + ".");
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
    }

    // ---- check-out digital ----------------------------------------------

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
        return checkoutDigital(id, meioPagamento, numeroCartao, cartaoSalvoId, lateCheckout,
                avaliacaoNota, avaliacaoComentario, null, null, null, null);
    }

    /** Check-out digital, com os dados completos do cartão (Asaas tokeniza no servidor). */
    public CheckoutResult checkoutDigital(String id, String meioPagamento, String numeroCartao,
                                          Long cartaoSalvoId, boolean lateCheckout,
                                          Integer avaliacaoNota, String avaliacaoComentario,
                                          String nomeTitular, String validade, String cvv, String remoteIp) {
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Check-out só pode ser feito após o pagamento da reserva.");
        }
        if (reserva.isCheckoutFeito()) {
            throw new IllegalStateException("O check-out desta reserva já foi feito.");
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
        long pontosComplemento = 0;
        if (reserva.getContaEmail() != null) {
            Optional<Conta> contaOpt = contasRepo.findById(reserva.getContaEmail());
            if (contaOpt.isPresent()) {
                Conta conta = contaOpt.get();
                BigDecimal mult = ClubeImperial.multiplicadorEfetivo(
                        conta.getPontosVitalicios(), conta.getDataNascimento(), hoje());
                BigDecimal baseJaCreditada = reserva.getValorPago()
                        .subtract(saldo.signum() > 0 ? saldo : BigDecimal.ZERO);
                BigDecimal restante = reserva.totalGeral().subtract(baseJaCreditada);
                pontosComplemento = ClubeImperial.pontosPorValor(restante.max(BigDecimal.ZERO), mult);
                if (pontosComplemento > 0) {
                    conta.setPontos(conta.getPontos() + pontosComplemento);
                    conta.setPontosVitalicios(conta.getPontosVitalicios() + pontosComplemento);
                    contasRepo.save(conta);
                    reserva.setPontosCreditadosConsumo(pontosComplemento);
                }
            }
        }
        long concluidas = reservasRepo.countByStatus(Reserva.Status.CONCLUIDA);
        reserva.setReciboNumero("REC-" + (concluidas + 1) + "-" + hoje().getYear());
        reserva.setLateCheckout(lateCheckout);
        reserva.setAvaliacaoNota(avaliacaoNota);
        reserva.setAvaliacaoComentario(avaliacaoComentario);
        reserva.setCheckoutFeito(true);
        reserva.setChaveLiberada(false);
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
    }

    /** Check-out simples (compatibilidade): avisa a camareira. O check-out
     *  SÓ conclui com o saldo zerado (lote 2, história 1): com saldo
     *  pendente, bloqueia com o valor — quite antes ("Pagar agora"). */
    public Reserva checkout(String id) {
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Check-out só pode ser pago após o pagamento da reserva.");
        }
        BigDecimal saldo = reserva.saldoRestante();
        if (saldo.signum() > 0) {
            throw new IllegalStateException("Check-out bloqueado: saldo pendente de " + brl(saldo)
                    + " — quite o saldo antes de concluir.");
        }
        reserva.setStatus(Reserva.Status.CONCLUIDA);
        reserva.setCheckoutFeito(true);
        reservasRepo.save(reserva);
        alertasRepo.save(new Alerta("camareira",
                "O quarto " + reserva.getQuartoNumero() + " foi pago e está vazio, pode ir limpar!",
                agora()));
        marcarEmLimpeza(reserva);
        return reserva;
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
        q.setEmManutencao(true);
        q.setManutencaoMotivo(motivo == null ? "" : motivo.trim());
        q.setManutencaoDesde(agora());
        q.setManutencaoPor(cargo + " (" + usuario + ")");
        quartosRepo.save(q);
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
        return out;
    }

    /**
     * Encerra a manutenção — só Governança ou Recepção (e a direção).
     * O quarto NUNCA volta direto para "Disponível": transita para
     * "Aguardando Limpeza" e só a Governança libera com "Limpeza concluída".
     */
    public Map<String, Object> encerrarManutencao(int numero, String cargo, String setor, String usuario) {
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
        q.setManutencaoMotivo(null);
        q.setManutencaoDesde(null);
        q.setManutencaoPor(null);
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
                CartaoSalvo cartao = cartoesRepo.findById(cartaoSalvoId)
                        .orElseThrow(() -> new IllegalArgumentException("Cartão salvo não encontrado."));
                if (cartao.getTokenAsaas() != null && !cartao.getTokenAsaas().isBlank()) {
                    resultado = pagamento.cobrarCartaoToken(reserva.getId(), saldo, cartao.getTokenAsaas(),
                            pagadorDe(reserva, remoteIp), 1);
                } else {
                    if ("ASAAS".equals(pagamento.nome())) {
                        throw new IllegalStateException(
                                "Este cartão salvo não tem token Asaas — digite o número do cartão para pagar.");
                    }
                    resultado = pagamento.cobrarCartao(reserva.getId(), saldo, cartao.getUltimos4(), 1);
                }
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
        reserva.setValorPago(reserva.getValorPago().add(saldo));
        return saldo;
    }

    /** Quita o saldo restante de uma reserva PAGA (check-in: "pagar o saldo agora"). */
    public Reserva quitarSaldo(String id, String meioPagamento, String numeroCartao, Long cartaoSalvoId) {
        return quitarSaldo(id, meioPagamento, numeroCartao, cartaoSalvoId, null, null, null, null);
    }

    /** Quita o saldo restante, com os dados completos do cartão (Asaas tokeniza no servidor). */
    public Reserva quitarSaldo(String id, String meioPagamento, String numeroCartao, Long cartaoSalvoId,
                              String nomeTitular, String validade, String cvv, String remoteIp) {
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Só é possível quitar o saldo depois do pagamento da reserva.");
        }
        pagarSaldoRestante(reserva, meioPagamento, numeroCartao, cartaoSalvoId,
                nomeTitular, validade, cvv, remoteIp);
        return reservasRepo.save(reserva);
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
        linha.put("documento", r.getDocumento() == null ? "" : r.getDocumento());
        linha.put("telefone", r.getTelefone() == null ? "" : r.getTelefone());
        linha.put("horaChegada", r.getHoraChegadaPrevista() == null ? "" : r.getHoraChegadaPrevista());
        return linha;
    }

    // ---- extrato ao vivo / ficar mais dias -------------------------------

    public Reserva lancarConsumo(String reservaId, String descricao, BigDecimal valor) {
        Reserva reserva = buscarReservaOuErro(reservaId);
        if (descricao == null || descricao.isBlank() || valor == null || valor.signum() <= 0) {
            throw new IllegalArgumentException("Informe descrição e valor maior que zero.");
        }
        reserva.addConsumo(new Consumo(descricao.trim(), valor, agora()));
        return reservasRepo.save(reserva);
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
        if (!com.imperialpalace.auth.AuthService.podeLancarConsumo(cargo, setorChamador)) {
            throw new AcessoNegadoException("Só a Recepção, o Spa e o Concierge lançam consumos no fólio.");
        }
        Reserva reserva = buscarReservaOuErro(reservaId);
        if (!reserva.isHospedada()) {
            throw new IllegalStateException("Só é possível lançar consumo numa reserva hospedada (check-in feito).");
        }
        if (descricao == null || descricao.isBlank() || valor == null || valor.signum() <= 0) {
            throw new IllegalArgumentException("Informe descrição e valor maior que zero.");
        }
        String setorNormalizado = normalizarSetorConsumo(setor, cargo, setorChamador);
        Consumo consumo = new Consumo(descricao.trim(), valor, agora());
        consumo.setSetor(setorNormalizado);
        consumo.setResponsavel(usuario == null ? cargo : cargo + " (" + usuario + ")");
        reserva.addConsumo(consumo);
        return reservasRepo.save(reserva);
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
            boolean direcao = "Gerente Geral".equals(cargo) || "Proprietário".equals(cargo);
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
        Reserva reserva = buscarReservaOuErro(reservaId);
        if (!reserva.isPago()) {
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
        return reservasRepo.save(reserva);
    }

    /**
     * Remover 1 unidade de um consumo do extrato (botão −; zera e some a linha).
     * Igual ao comportamento do site ao vivo: só depois do pagamento.
     */
    public Reserva removerConsumo(String reservaId, String item) {
        Reserva reserva = buscarReservaOuErro(reservaId);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Faça o pagamento da reserva antes de ajustar o extrato.");
        }
        Consumo linha = reserva.getConsumos().stream()
                .filter(c -> c.getDescricao().equals(item))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Item não encontrado no extrato."));
        linha.setQuantidade(linha.getQuantidade() - 1);
        if (linha.getQuantidade() <= 0) {
            reserva.getConsumos().remove(linha);
        }
        return reservasRepo.save(reserva);
    }

    /** Lista de usuários para os filtros do painel administrativo (só liderança). */
    public List<Map<String, Object>> listarUsuarios() {
        return contasRepo.findAll().stream().map(c -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("usuario", c.getEmail());
            linha.put("nome", c.getNome());
            linha.put("cargo", c.getCargo() == null ? "" : c.getCargo());
            linha.put("setor", c.getSetor() == null ? "" : c.getSetor());
            linha.put("tipo", "GUEST".equals(c.getTipo()) ? "Hóspede" : "Equipe");
            linha.put("plano", c.getPlano());
            linha.put("pontos", c.getPontos());
            linha.put("dataNascimento", c.getDataNascimento() == null ? "" : c.getDataNascimento().toString());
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
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
            throw new IllegalStateException("Só é possível ficar mais dias após o pagamento da reserva.");
        }
        if (diasAdicionais < 1) {
            throw new IllegalArgumentException("Informe pelo menos 1 dia a mais.");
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
        reservasRepo.save(reserva);
        return new ExtensaoResult(false,
                "Estadia estendida até " + novoCheckout + ". A diferença entra no extrato e é paga no check-out.",
                null, reserva);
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
        if (checkin == null || checkout == null || !checkout.isAfter(checkin)) {
            throw new IllegalArgumentException("Check-out precisa ser depois do check-in.");
        }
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
        if (checkin == null || checkout == null || !checkout.isAfter(checkin)) {
            throw new IllegalArgumentException("Check-out precisa ser depois do check-in.");
        }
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
        cuponsRepo.findByCodigoIgnoreCase(reserva.getCupomCodigo()).ifPresent(c -> {
            BigDecimal base = reserva.totalDiarias()
                    .subtract(reserva.getDescontoPlano() == null ? BigDecimal.ZERO : reserva.getDescontoPlano())
                    .max(BigDecimal.ZERO);
            reserva.setDescontoCupom(descontoDoCupom(c, base));
        });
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
        if (!com.imperialpalace.auth.AuthService.podeRealocar(cargo, setor)) {
            throw new AcessoNegadoException("Só a Recepção e o Gerente Geral podem realocar hóspedes.");
        }
        if (isentarDiferenca && !com.imperialpalace.auth.AuthService.ehGerenteGeral(cargo)) {
            throw new AcessoNegadoException("Só o Gerente Geral pode isentar a diferença da realocação.");
        }
        Reserva reserva = buscarReservaOuErro(id);
        if (!reserva.isPago()) {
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
    }

    /** Quartos livres e limpos que comportam a reserva (para a realocação). */
    public List<Map<String, Object>> realocacaoOpcoes(String id, String cargo, String setor) {
        if (!com.imperialpalace.auth.AuthService.podeRealocar(cargo, setor)) {
            throw new AcessoNegadoException("Só a Recepção e o Gerente Geral podem realocar hóspedes.");
        }
        Reserva reserva = buscarReservaOuErro(id);
        return listarQuartos().stream()
                .filter(q -> q.getNumero() != reserva.getQuartoNumero())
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
        notificacoesRepo.save(new Notificacao(destinatario, titulo, mensagem, tipo, agora()));
    }

    /** Notificações gerais + as da conta, mais recentes primeiro. */
    public List<Notificacao> listarNotificacoes(String email) {
        List<String> dest = email == null ? List.of("GERAL") : List.of("GERAL", email);
        return notificacoesRepo.findByDestinatarioInOrderByCriadoEmDesc(dest);
    }

    public long contarNaoLidas(String email) {
        List<String> dest = email == null ? List.of("GERAL") : List.of("GERAL", email);
        return notificacoesRepo.countByDestinatarioInAndLidaFalse(dest);
    }

    public void marcarNotificacoesLidas(String email) {
        List<Notificacao> lista = listarNotificacoes(email);
        for (Notificacao n : lista) {
            if (!n.isLida()) {
                n.setLida(true);
                notificacoesRepo.save(n);
            }
        }
    }

    // ---- cartões salvos ----------------------------------------------------

    /** Guarda o cartão: só bandeira, últimos 4 dígitos, nome e validade. */
    public CartaoSalvo salvarCartao(String contaEmail, String numeroCartao, String nomeTitular, String validade) {
        return salvarCartao(contaEmail, numeroCartao, nomeTitular, validade, null);
    }

    /** Salva o cartão (só bandeira + últimos 4; o token Asaas, quando há, permite pagar sem redigitar). */
    public CartaoSalvo salvarCartao(String contaEmail, String numeroCartao, String nomeTitular,
                                    String validade, String tokenAsaas) {
        String digitos = numeroCartao == null ? "" : numeroCartao.replaceAll("\\D", "");
        if (!DemoPaymentProvider.luhnValido(digitos)) {
            throw new IllegalArgumentException("Número do cartão inválido.");
        }
        String bandeira = digitos.startsWith("4") ? "Visa"
                : digitos.startsWith("5") ? "Mastercard"
                : digitos.startsWith("3") ? "Amex" : "Cartão";
        CartaoSalvo cartao = new CartaoSalvo(contaEmail, bandeira,
                digitos.substring(digitos.length() - 4),
                nomeTitular == null ? "" : nomeTitular.trim(),
                validade == null ? "" : validade.trim(), agora());
        cartao.setTokenAsaas(tokenAsaas);
        return cartoesRepo.save(cartao);
    }

    public List<CartaoSalvo> listarCartoes(String contaEmail) {
        return cartoesRepo.findByContaEmailOrderByCriadoEmDesc(contaEmail);
    }

    public void removerCartao(long id, String contaEmail) {
        CartaoSalvo cartao = cartoesRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cartão não encontrado."));
        if (!cartao.getContaEmail().equals(contaEmail)) {
            throw new IllegalStateException("Este cartão não pertence a esta conta.");
        }
        cartoesRepo.delete(cartao);
    }

    // ---- planos e clube (conta do hóspede) ---------------------------------

    /** Troca o plano da conta; null/vazio cancela o plano (volta a pagar o valor cheio). */
    public Conta trocarPlano(String contaEmail, String planoNome) {
        Conta conta = contasRepo.findById(contaEmail)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        Plano plano = Plano.de(planoNome);
        conta.setPlano(plano == null ? null : plano.name());
        return contasRepo.save(conta);
    }

    public Conta salvarPreferencias(String contaEmail, String preferenciasJson) {
        Conta conta = contasRepo.findById(contaEmail)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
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
        return clube;
    }

    // ---- painel administrativo ---------------------------------------------

    /** Documento do painel de um cargo de liderança (6 abas), em JSON. */
    public String painelAdmin(String cargo) {
        return paineisRepo.findById(cargo)
                .map(PainelDoc::getConteudo)
                .orElse(painelPadraoJson(cargo));
    }

    public void salvarPainelAdmin(String cargo, String conteudoJson) {
        if (!com.imperialpalace.auth.AuthService.ehLideranca(cargo)) {
            throw new IllegalStateException("Só os cargos de liderança têm painel administrativo.");
        }
        // Quem não vê o financeiro não pode mudar os números dele: o
        // documento guardado perderia receita/lucro se alguém sem acesso
        // salvasse o documento que recebeu sem esses campos.
        if (!com.imperialpalace.auth.AuthService.podeVerFinanceiro(cargo)) {
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> novo = JSON.readValue(conteudoJson, Map.class);
                @SuppressWarnings("unchecked")
                Map<String, Object> atual = JSON.readValue(painelAdmin(cargo), Map.class);
                for (String chave : List.of("receita", "despesas", "lucro", "financeiroMensal")) {
                    if (!java.util.Objects.equals(novo.get(chave), atual.get(chave))) {
                        throw new com.imperialpalace.web.AcessoNegadoException(
                                "Só Proprietário, Gerente Geral e Gerente Financeiro podem mudar os números financeiros.");
                    }
                }
                Object indNovo = novo.get("indicadores");
                Object indAtual = atual.get("indicadores");
                if (indNovo instanceof Map<?, ?> mNovo && indAtual instanceof Map<?, ?> mAtual) {
                    for (String chave : List.of("Receita", "Despesas", "Lucro")) {
                        if (!java.util.Objects.equals(mNovo.get(chave), mAtual.get(chave))) {
                            throw new com.imperialpalace.web.AcessoNegadoException(
                                    "Só Proprietário, Gerente Geral e Gerente Financeiro podem mudar os números financeiros.");
                        }
                    }
                }
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("Conteúdo do painel inválido.");
            }
        }
        paineisRepo.save(new PainelDoc(cargo, conteudoJson, agora()));
    }

    // ---- equipe ----------------------------------------------------------

    public List<Alerta> listarAlertas() {
        return alertasRepo.findAll().stream()
                .sorted(Comparator.comparing(Alerta::getQuando).reversed()).toList();
    }

    private Reserva buscarReservaOuErro(String id) {
        verificarExpiracoes();
        return reservasRepo.findById(id)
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
                .filter(q -> q.numero() != quarto.numero()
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
