package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Cupom;
import com.imperialpalace.model.Quarto;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.CupomRepository;
import com.imperialpalace.repository.ReservaRepository;
import com.imperialpalace.web.AcessoNegadoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Auditoria de qualidade (backend): regressões dos críticos/altos corrigidos
 * (plano sem assinar, repagamento, IDOR de cartão, datas/pontos,
 * estados terminais, cupom, quarto, KPIs, sessão, notificações).
 * Relógio fixo: 12/11/2026 (quinta).
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class SegurancaServiceTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);
    private static final String CARTAO = "4111111111111111";

    @Autowired private HotelService hotel;
    @Autowired private AuthService auth;
    @Autowired private ContaRepository contas;
    @Autowired private ReservaRepository reservasRepo;
    @Autowired private CupomRepository cuponsRepo;

    private String email;

    @BeforeEach
    void criarHospede() {
        email = "seg." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Hóspede Seg", email, "senha123");
    }

    private Reserva criarPaga(int quarto, LocalDate ci, LocalDate co) {
        Reserva r = hotel.criarReserva(quarto, "Hóspede Seg", ci, co, email, null, 0, 2, false, false, false);
        return hotel.pagarCartao(r.getId(), CARTAO, 1);
    }

    @Test
    void planoPremiumSemAssinarNaoDaDescontoEAssinarAtivaNaHora() {
        // Pedir PREMIUM no corpo sem assinar: desconto zero.
        Reserva r = hotel.criarReserva(402, "Hóspede Seg", DIA.plusDays(5), DIA.plusDays(7),
                email, "PREMIUM", 0, 2, false, false, false);
        assertEquals(0, r.getDescontoPlano().compareTo(BigDecimal.ZERO));
        // §66: assinar o Premium ativa na hora (sem pendente) e a reserva
        // seguinte já usa os 30% — valores fechados em PlanosDescontoTest.
        Conta c = hotel.trocarPlano(email, "PREMIUM");
        assertEquals("PREMIUM", c.getPlano());
        assertNull(c.getPlanoPendente());
        Reserva r2 = hotel.criarReserva(403, "Hóspede Seg", DIA.plusDays(5), DIA.plusDays(7),
                email, null, 0, 2, false, false, false);
        assertEquals(0, r2.totalDiarias().multiply(new BigDecimal("0.30"))
                .setScale(2, java.math.RoundingMode.HALF_UP)
                .compareTo(r2.getDescontoPlano()));
        // Cancelar/downgrade volta ao Essencial (10%), sem pendente.
        Conta c2 = hotel.trocarPlano(email, null);
        assertEquals("ESSENCIAL", c2.getPlano());
        assertNull(c2.getPlanoPendente());
        // Equipe não assina plano de hóspede.
        assertThrows(AcessoNegadoException.class,
                () -> hotel.trocarPlano("camareira@imperialpalace.com", "PREMIUM"));
    }

    @Test
    void repagarPagaEhIdempotenteECanceladaNaoPaga() {
        Reserva paga = criarPaga(402, DIA.plusDays(5), DIA.plusDays(7));
        String chave = paga.getChaveDigital();
        BigDecimal valor = paga.getValorPago();
        Reserva deNovo = hotel.pagarCartao(paga.getId(), CARTAO, 1);
        assertEquals(chave, deNovo.getChaveDigital(), "repagar não troca a chave");
        assertEquals(valor, deNovo.getValorPago(), "repagar não cobra de novo");
        Reserva pixDeNovo = hotel.gerarPix(paga.getId());
        assertEquals(Reserva.Status.PAGA, pixDeNovo.getStatus());

        Reserva cancelada = hotel.cancelarReserva(paga.getId(), email, "Cliente");
        assertEquals(Reserva.Status.CANCELADA, cancelada.getStatus());
        assertNull(cancelada.getChaveDigital(), "chave revogada no cancelamento");
        assertThrows(IllegalStateException.class, () -> hotel.pagarCartao(paga.getId(), CARTAO, 1));
        assertThrows(IllegalStateException.class, () -> hotel.gerarPix(paga.getId()));
    }

    @Test
    void cartaoSalvoDeOutroHospedeNaoPagaNemSaldo() {
        String outro = "seg2." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Outro", outro, "senha123");
        var cartaoOutro = hotel.salvarCartao(outro, CARTAO, "Outro", "12/30");
        Reserva r = hotel.criarReserva(402, "Hóspede Seg", DIA.plusDays(5), DIA.plusDays(7),
                email, null, 0, 2, false, false, false);
        assertThrows(AcessoNegadoException.class,
                () -> hotel.pagarComCartaoSalvo(r.getId(), cartaoOutro.getId(), 1));
        hotel.pagarCartao(r.getId(), CARTAO, 1);
        hotel.pedirNoQuarto(r.getId(), "Água — frigobar", 1);
        assertThrows(AcessoNegadoException.class,
                () -> hotel.quitarSaldo(r.getId(), "CARTAO", null, cartaoOutro.getId()));
        // DTO do cartão não expõe token nem e-mail.
        var view = HotelService.cartaoView(cartaoOutro);
        assertFalse(view.containsKey("tokenAsaas"));
        assertFalse(view.containsKey("contaEmail"));
    }

    @Test
    void datasPassadasTetoEPontosInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(402, "X",
                DIA.minusDays(1), DIA.plusDays(1), email, null, 0, 2, false, false, false));
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(402, "X",
                DIA.plusDays(1), DIA.plusDays(62), email, null, 0, 2, false, false, false));
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(402, "X",
                DIA.plusDays(400), DIA.plusDays(402), email, null, 0, 2, false, false, false));
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(402, "X",
                DIA.plusDays(1), DIA.plusDays(2), email, null, -1000, 2, false, false, false));
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(402, "X",
                DIA.plusDays(1), DIA.plusDays(2), email, null, 0, 0, false, false, false));
        // Pontos com desconto maior que as diárias: recusado.
        Conta c = contas.findById(email).orElseThrow();
        c.setPontos(1_000_000);
        contas.save(c);
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(406, "X",
                DIA.plusDays(1), DIA.plusDays(2), email, null, 100_000, 2, false, false, false));
    }

    @Test
    void cancelarDevolvePontosEcupom() {
        Conta c = contas.findById(email).orElseThrow();
        c.setPontos(1000);
        contas.save(c);
        Reserva r = hotel.criarReserva(402, "Hóspede Seg", DIA.plusDays(10), DIA.plusDays(12),
                email, null, 1000, 2, false, false, false, "BEMVINDO10");
        hotel.pagarCartao(r.getId(), CARTAO, 1);
        assertEquals(0, contas.findById(email).orElseThrow().getPontos());
        int usosAntes = cuponsRepo.findByCodigoIgnoreCase("BEMVINDO10").orElseThrow().getUsos();
        hotel.cancelarReserva(r.getId(), email, "Cliente");
        assertEquals(1000, contas.findById(email).orElseThrow().getPontos(),
                "cancelamento devolve os pontos usados");
        assertEquals(usosAntes - 1,
                cuponsRepo.findByCodigoIgnoreCase("BEMVINDO10").orElseThrow().getUsos(),
                "cancelamento devolve o uso do cupom");
    }

    @Test
    void checkoutSemCheckinEAvaliacaoForaDaFaixaSaoRecusados() {
        Reserva futura = criarPaga(402, DIA.plusDays(5), DIA.plusDays(7));
        assertThrows(IllegalStateException.class, () -> hotel.checkoutDigital(
                futura.getId(), "CARTAO", CARTAO, null, false, 5, "ok"));
        assertThrows(IllegalStateException.class, () -> hotel.checkout(futura.getId()));

        Reserva hoje = criarPaga(403, DIA, DIA.plusDays(2));
        hotel.checkinOnline(hoje.getId(), "Hóspede Seg", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
        assertThrows(IllegalArgumentException.class, () -> hotel.checkoutDigital(
                hoje.getId(), "CARTAO", CARTAO, null, false, 999, "nota absurda"));
    }

    @Test
    void lateCheckoutCobraMetadeDaDiariaUmaVez() {
        Reserva r = criarPaga(406, DIA, DIA.plusDays(1));
        hotel.checkinOnline(r.getId(), "Hóspede Seg", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
        // 1ª chamada com late checkout sem meio de pagamento: lança o
        // consumo (250 = 50% de 500) e bloqueia por saldo.
        assertThrows(IllegalStateException.class, () -> hotel.checkoutDigital(
                r.getId(), null, null, null, true, 5, "ok"));
        Reserva comLate = reservasRepo.findById(r.getId()).orElseThrow();
        assertEquals(new BigDecimal("250.00"), comLate.saldoRestante());
        // Retry pagando: não lança o late de novo.
        var out = hotel.checkoutDigital(r.getId(), "CARTAO", CARTAO, null, true, 5, "ok");
        assertEquals(new BigDecimal("250.00"), out.saldoPago());
        assertEquals(Reserva.Status.CONCLUIDA, out.reserva().getStatus());
        assertNull(out.reserva().getChaveDigital(), "chave revogada no check-out");
    }

    @Test
    void estadosTerminaisNaoFuram() {
        Reserva r = criarPaga(402, DIA, DIA.plusDays(2));
        hotel.checkinOnline(r.getId(), "Hóspede Seg", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
        hotel.checkoutDigital(r.getId(), "CARTAO", CARTAO, null, false, 5, "ok");
        assertThrows(IllegalStateException.class, () -> hotel.checkin(r.getId()));
        assertThrows(IllegalStateException.class, () -> hotel.liberarChave(r.getId()));
        assertThrows(IllegalStateException.class, () -> hotel.pedirNoQuarto(r.getId(), "Água — frigobar", 1));
        assertThrows(IllegalStateException.class, () -> hotel.removerConsumo(r.getId(), "Água — frigobar"));
    }

    @Test
    void webhookValorDivergenteOuReservaCanceladaNaoConfirma() {
        Reserva r = hotel.criarReserva(402, "Hóspede Seg", DIA.plusDays(5), DIA.plusDays(7),
                email, null, 0, 2, false, false, false);
        hotel.gerarPix(r.getId());
        Reserva divergente = hotel.confirmarPagamentoExterno(r.getId(), "pay_x",
                new BigDecimal("1.00"), "PIX (teste)");
        assertEquals(Reserva.Status.AGUARDANDO_PIX, divergente.getStatus(),
                "valor divergente não confirma");
        Reserva certa = hotel.confirmarPagamentoExterno(r.getId(), "pay_x",
                r.totalAPagar(), "PIX (teste)");
        assertEquals(Reserva.Status.PAGA, certa.getStatus());

        Reserva r2 = criarPaga(403, DIA.plusDays(5), DIA.plusDays(7));
        hotel.cancelarReserva(r2.getId(), email, "Cliente");
        Reserva terminal = hotel.confirmarPagamentoExterno(r2.getId(), "pay_y",
                r2.totalAPagar(), "PIX (teste)");
        assertEquals(Reserva.Status.CANCELADA, terminal.getStatus(),
                "pagamento em reserva cancelada não ressuscita a reserva");
    }

    @Test
    void cupomExpiradoNaHoraDePagarSaiComNovoTotal() {
        Reserva r = hotel.criarReserva(402, "Hóspede Seg", DIA.plusDays(10), DIA.plusDays(12),
                email, null, 0, 2, false, false, false, "BEMVINDO10");
        assertTrue(r.getDescontoCupom().signum() > 0);
        Cupom cupom = cuponsRepo.findByCodigoIgnoreCase("BEMVINDO10").orElseThrow();
        java.time.LocalDate validadeOriginal = cupom.getValidadeFim();
        cupom.setValidadeFim(DIA.minusDays(1));
        cuponsRepo.save(cupom);
        // PIX gerado (30 min); o cupom vence nesse meio-tempo.
        hotel.gerarPix(r.getId());
        Reserva aguardando = reservasRepo.findById(r.getId()).orElseThrow();
        aguardando.setTravaExpiraEm(java.time.Instant.parse("2026-11-12T09:00:00Z"));
        reservasRepo.save(aguardando);
        IllegalStateException erro = assertThrows(IllegalStateException.class,
                () -> hotel.pagarCartao(r.getId(), CARTAO, 1));
        assertTrue(erro.getMessage().contains("Novo total"), erro.getMessage());
        assertEquals(0, reservasRepo.findById(r.getId()).orElseThrow()
                .getDescontoCupom().compareTo(BigDecimal.ZERO));
        // Restaura a validade: o banco de teste é compartilhado entre classes.
        cupom.setValidadeFim(validadeOriginal);
        cuponsRepo.save(cupom);
    }

    @Test
    void quartoValidadoSemMassAssignmentERemocaoBloqueada() {
        Quarto invalido = new Quarto(499, "Teste", "Teste", "", "", 2, 20,
                new BigDecimal("-100"), "");
        assertThrows(IllegalArgumentException.class,
                () -> hotel.criarQuarto("Gerente Geral", invalido));
        Quarto dados = new Quarto(499, "Teste", "Teste", "", "", 2, 20,
                new BigDecimal("300"), "");
        dados.setEmManutencao(true);
        dados.setEmLimpeza(true);
        dados.setDescontoPercentual(90);
        Quarto criado = hotel.criarQuarto("Gerente Geral", dados);
        assertFalse(criado.isEmManutencao(), "mass assignment de manutenção ignorado");
        assertFalse(criado.isEmLimpeza());
        assertEquals(0, criado.getDescontoPercentual());

        criarPaga(499, DIA.plusDays(5), DIA.plusDays(7));
        assertThrows(IllegalStateException.class,
                () -> hotel.removerQuarto("Gerente Geral", "gg@imperialpalace.com", 499));
    }

    @Test
    void kpisPeriodoInvalidoETravaNaoContaOcupado() {
        assertThrows(IllegalArgumentException.class, () -> hotel.kpis("ano"));
        hotel.criarReserva(402, "Hóspede Seg", DIA, DIA.plusDays(2),
                email, null, 0, 2, false, false, false);
        var linha = hotel.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 402).findFirst().orElseThrow();
        assertEquals(false, linha.get("ocupado"), "trava não é ocupação");
        assertEquals(true, linha.get("bloqueado"));
        assertEquals(false, linha.get("disponivel"));
    }

    @Test
    void manutencaoComPrazoNaoBloqueiaFuturoDistante() {
        hotel.iniciarManutencao(403, "Governanta", "Governança",
                "governanta@imperialpalace.com", "Pintura", DIA.plusDays(3));
        assertFalse(hotel.disponibilidade(403, DIA.plusDays(1), DIA.plusDays(2)).disponivel());
        assertTrue(hotel.disponibilidade(403, DIA.plusDays(10), DIA.plusDays(12)).disponivel(),
                "depois da previsão de liberação o quarto vende");
        assertTrue(hotel.quartosLivres(DIA.plusDays(1), DIA.plusDays(2)).stream()
                .noneMatch(q -> (int) q.get("numero") == 403));
        hotel.encerrarManutencao(403, "Governanta", "Governança", "governanta@imperialpalace.com");
        Quarto q = hotel.quarto(403).orElseThrow();
        assertTrue(q.isEmLimpeza(), "manutenção encerrada vai para limpeza");
        assertEquals("Pintura", q.getManutencaoMotivo(), "histórico preservado");
        assertNotNull(q.getManutencaoEncerradaEm());
    }

    @Test
    void fotoMagicBytesECpfComLetras() {
        String fakeJpeg = "data:image/jpeg;base64," + java.util.Base64.getEncoder()
                .encodeToString("não é jpeg".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validarFoto(fakeJpeg));
        assertFalse(CpfValidator.cpfValido("5299822472A"));
        assertTrue(CpfValidator.cpfValido("529.982.247-25"));
    }

    @Test
    void sessaoRevogadaAoTrocarSenhaECadastroDominioEquipe() {
        AuthService.Sessao s1 = auth.login(email, "senha123").orElseThrow();
        AuthService.Sessao s2 = auth.login(email, "senha123").orElseThrow();
        auth.trocarSenha(email, "senha123", "novaSenha1", "novaSenha1", s2.token());
        assertTrue(auth.validarToken(s1.token()).isEmpty(), "outra sessão revogada");
        assertTrue(auth.validarToken(s2.token()).isPresent(), "sessão atual continua");
        assertThrows(IllegalArgumentException.class,
                () -> auth.cadastroCliente("Falso", "novo@imperialpalace.com", "senha123"));
        assertThrows(AcessoNegadoException.class,
                () -> auth.excluirConta("camareira@imperialpalace.com", "imperial123"));
    }

    @Test
    void notificacaoGeralLidaPorUsuario() {
        hotel.notificar("GERAL", "Aviso", "Manutenção programada.", "geral");
        String outro = "seg3." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Outro", outro, "senha123");
        long antes = hotel.contarNaoLidas(outro);
        hotel.marcarNotificacoesLidas(email);
        assertEquals(antes, hotel.contarNaoLidas(outro),
                "marcar lidas não apaga o sino dos outros");
    }

    @Test
    void bandeirasEloEMastercard2() {
        assertEquals("Elo", HotelService.bandeiraDoCartao("6362970000457013"));
        assertEquals("Mastercard", HotelService.bandeiraDoCartao("2223000048400011"));
        assertEquals("Visa", HotelService.bandeiraDoCartao("4111111111111111"));
        assertEquals("Amex", HotelService.bandeiraDoCartao("378282246310005"));
    }

    /** Provedor fake: PIX já pago no provedor, reembolso recusado. */
    private com.imperialpalace.payment.PaymentProvider provedorFake(
            java.util.function.Supplier<java.math.BigDecimal> valorPago) {
        return new com.imperialpalace.payment.PaymentProvider() {
            public String nome() { return "FAKE"; }
            public com.imperialpalace.payment.PaymentProvider.PaymentResult cobrarCartao(
                    String id, BigDecimal valor, String u4, int parcelas) {
                return com.imperialpalace.payment.PaymentProvider.PaymentResult.recusado("fake");
            }
            public com.imperialpalace.payment.PaymentProvider.PaymentResult criarPix(String id, BigDecimal valor) {
                return com.imperialpalace.payment.PaymentProvider.PaymentResult.recusado("fake");
            }
            public com.imperialpalace.payment.PaymentProvider.PagamentoExterno consultarPagamento(String externoId) {
                return new com.imperialpalace.payment.PaymentProvider.PagamentoExterno("RECEIVED", null, valorPago.get());
            }
            public boolean reembolsar(String externoId, BigDecimal valor) { return false; }
        };
    }

    private Object alvo() {
        return org.springframework.test.util.AopTestUtils.getTargetObject(hotel);
    }

    private void trocarProvedor(Object fake) throws Exception {
        var campo = HotelService.class.getDeclaredField("pagamento");
        campo.setAccessible(true);
        campo.set(alvo(), fake);
    }

    private Object provedorAtual() throws Exception {
        var campo = HotelService.class.getDeclaredField("pagamento");
        campo.setAccessible(true);
        return campo.get(alvo());
    }

    @Test
    void pixPagoNoLimiteNaoEhCanceladoNaExpiracao() throws Exception {
        Reserva r = hotel.criarReserva(402, "Hóspede Seg", DIA.plusDays(5), DIA.plusDays(7),
                email, null, 0, 2, false, false, false);
        hotel.gerarPix(r.getId());
        Reserva aguardando = reservasRepo.findById(r.getId()).orElseThrow();
        aguardando.setPagamentoExternoId("pay_limite");
        aguardando.setPixExpiraEm(java.time.Instant.parse("2026-11-12T09:00:00Z"));
        aguardando.setTravaExpiraEm(java.time.Instant.parse("2026-11-12T09:00:00Z"));
        reservasRepo.save(aguardando);
        Object original = provedorAtual();
        try {
            trocarProvedor(provedorFake(() -> aguardando.totalAPagar()));
            hotel.verificarExpiracoes();
        } finally {
            trocarProvedor(original);
        }
        assertEquals(Reserva.Status.PAGA,
                reservasRepo.findById(r.getId()).orElseThrow().getStatus(),
                "PIX pago no provedor confirma em vez de expirar");
    }

    @Test
    void reembolsoRecusadoFicaPendenteRegistrado() throws Exception {
        Reserva r = criarPaga(403, DIA.plusDays(5), DIA.plusDays(7));
        Reserva paga = reservasRepo.findById(r.getId()).orElseThrow();
        paga.setPagamentoExternoId("pay_cartao_1");
        reservasRepo.save(paga);
        Object original = provedorAtual();
        try {
            trocarProvedor(provedorFake(() -> paga.totalAPagar()));
            Reserva cancelada = hotel.cancelarReserva(r.getId(), email, "Cliente");
            assertTrue(cancelada.getReembolsoPendente().signum() > 0,
                    "reembolso recusado fica registrado como pendente");
        } finally {
            trocarProvedor(original);
        }
    }
}
