package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Cupom;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.AuditoriaRepository;
import com.imperialpalace.repository.CupomRepository;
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
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Quarta revisão de qualidade: fólio/consumo e check-out com saldo,
 * upgrade/realocação de quarto, precificação dinâmica e cupons.
 * Relógio fixo em 12/11/2026 (quinta-feira, 07h em São Paulo):
 * - 402 (Vista Piscina, R$ 780): qui 780, sex/sáb 936;
 * - 406 (Deluxe, R$ 500): qui 500, sex/sáb 600;
 * - 403 (Família, R$ 950, cap. 5), 404 (Imperial, R$ 1.250, cap. 4).
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class FolioRealocacaoPrecificacaoTest {

    @Autowired
    private HotelService hotel;
    @Autowired
    private AuthService auth;
    @Autowired
    private CupomRepository cupons;
    @Autowired
    private AuditoriaRepository auditorias;

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    private String hospedeEmail;

    @BeforeEach
    void criarHospede() {
        hospedeEmail = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Hóspede Teste", hospedeEmail, "senha123");
    }

    private Reserva criar(int quarto, LocalDate ci, LocalDate co) {
        return hotel.criarReserva(quarto, "Hóspede Teste", ci, co, hospedeEmail, null, 0, 2, false, false, false);
    }

    private Reserva criar(int quarto, LocalDate ci, LocalDate co, int hospedes) {
        return hotel.criarReserva(quarto, "Hóspede Teste", ci, co, hospedeEmail, null, 0, hospedes, false, false, false);
    }

    private Reserva pagar(Reserva r) {
        return hotel.pagarCartao(r.getId(), "4111111111111111", 1);
    }

    private void checkinOnline(String reservaId) {
        hotel.checkinOnline(reservaId, "Hóspede Teste", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
    }

    private Reserva hospedada(int quarto, LocalDate ci, LocalDate co) {
        Reserva r = pagar(criar(quarto, ci, co));
        checkinOnline(r.getId());
        return hotel.buscarReserva(r.getId()).orElseThrow();
    }

    private Cupom novoCupom(String codigo, String tipo, BigDecimal valor,
                            LocalDate ini, LocalDate fim, Integer limite, BigDecimal minimo) {
        Cupom c = new Cupom();
        c.setCodigo(codigo);
        c.setTipo(tipo);
        c.setValor(valor);
        c.setValidadeInicio(ini);
        c.setValidadeFim(fim);
        c.setLimiteUsos(limite);
        c.setValorMinimo(minimo);
        c.setAtivo(true);
        return c;
    }

    // ---- história 1: consumo no fólio e fechamento de conta ----

    @Test
    void consumoSoEmReservaHospedada() {
        Reserva r = pagar(criar(402, DIA, DIA.plusDays(2)));
        // Só PAGA, sem check-in: a equipe NÃO lança.
        assertThrows(IllegalStateException.class, () ->
                hotel.lancarConsumo(r.getId(), "Massagem relaxante", new BigDecimal("180.00"),
                        "Spa", "Massoterapeuta", "Spa e Massagem", "massoterapeuta@imperialpalace.com"));
        checkinOnline(r.getId());
        Reserva comSpa = hotel.lancarConsumo(r.getId(), "Massagem relaxante", new BigDecimal("180.00"),
                "Spa", "Massoterapeuta", "Spa e Massagem", "massoterapeuta@imperialpalace.com");
        assertEquals(new BigDecimal("180.00"), comSpa.totalConsumos());
        assertEquals(new BigDecimal("180.00"), comSpa.saldoRestante());
        assertEquals("Spa", comSpa.getConsumos().get(0).getSetor());
        assertTrue(comSpa.getConsumos().get(0).getResponsavel().contains("Massoterapeuta"));
        Reserva comTransfer = hotel.lancarConsumo(r.getId(), "Transfer aeroporto", new BigDecimal("120.00"),
                "Concierge", "Concierge", "Recepção e Reservas", "concierge@imperialpalace.com");
        assertEquals(new BigDecimal("300.00"), comTransfer.totalConsumos());
        assertEquals(new BigDecimal("300.00"), comTransfer.saldoRestante());
        assertEquals("Concierge", comTransfer.getConsumos().get(1).getSetor());
    }

    @Test
    void consumoPorCargoNegadoESetorProprio() {
        Reserva r = hospedada(402, DIA, DIA.plusDays(2));
        // Governança não lança consumo.
        assertThrows(AcessoNegadoException.class, () ->
                hotel.lancarConsumo(r.getId(), "Massagem", new BigDecimal("180.00"),
                        "Spa", "Governanta", "Governança", "governanta@imperialpalace.com"));
        // O Spa não lança consumo do Concierge.
        assertThrows(AcessoNegadoException.class, () ->
                hotel.lancarConsumo(r.getId(), "Transfer", new BigDecimal("120.00"),
                        "Concierge", "Massoterapeuta", "Spa e Massagem", "massoterapeuta@imperialpalace.com"));
        // Gerente Geral pode lançar em qualquer setor.
        Reserva ok = hotel.lancarConsumo(r.getId(), "Transfer", new BigDecimal("120.00"),
                "Concierge", "Gerente Geral", "Direção", "gerente.geral@imperialpalace.com");
        assertEquals("Concierge", ok.getConsumos().get(0).getSetor());
        // Sem setor informado, vale o setor de quem lançou.
        Reserva recepcao = hotel.lancarConsumo(r.getId(), "Taxa de late check-out", new BigDecimal("50.00"),
                null, "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com");
        assertEquals("Recepção", recepcao.getConsumos().get(1).getSetor());
    }

    @Test
    void folioSomaDiariasExtrasConsumosMenosPago() {
        Reserva r = hotel.criarReserva(402, "Hóspede Teste", DIA, DIA.plusDays(2),
                hospedeEmail, null, 0, 2, true, false, false);
        pagar(r);
        checkinOnline(r.getId());
        hotel.lancarConsumo(r.getId(), "Massagem relaxante", new BigDecimal("180.00"),
                "Spa", "Massoterapeuta", "Spa e Massagem", "massoterapeuta@imperialpalace.com");
        Reserva atual = hotel.buscarReserva(r.getId()).orElseThrow();
        // Diárias qui 780 + sex 936 = 1.716; taxa 171,60; spa 150 → 2.037,60 pagos.
        assertEquals(new BigDecimal("1716.00"), atual.totalDiarias());
        assertEquals(new BigDecimal("2037.60"), atual.totalAPagar());
        assertEquals(new BigDecimal("2037.60"), atual.getValorPago());
        // Fólio: 2.037,60 + consumo 180 = 2.217,60; saldo = 180,00.
        assertEquals(new BigDecimal("2217.60"), atual.totalGeral());
        assertEquals(new BigDecimal("180.00"), atual.saldoRestante());
    }

    @Test
    void checkoutRecepcaoBloqueiaComSaldoEPermiteAposQuitar() {
        Reserva r = hospedada(402, DIA, DIA.plusDays(2));
        hotel.lancarConsumo(r.getId(), "Massagem relaxante", new BigDecimal("180.00"),
                "Spa", "Massoterapeuta", "Spa e Massagem", "massoterapeuta@imperialpalace.com");
        IllegalStateException bloqueado = assertThrows(IllegalStateException.class,
                () -> hotel.checkout(r.getId()));
        assertTrue(bloqueado.getMessage().contains("180,00"),
                "o bloqueio mostra o saldo: " + bloqueado.getMessage());
        assertFalse(hotel.quarto(402).orElseThrow().isEmLimpeza(), "não foi para limpeza");
        Reserva quitada = hotel.quitarSaldo(r.getId(), "PIX", null, null);
        assertEquals(new BigDecimal("0.00"), quitada.saldoRestante());
        Reserva concluida = hotel.checkout(r.getId());
        assertEquals(Reserva.Status.CONCLUIDA, concluida.getStatus());
        assertTrue(hotel.quarto(402).orElseThrow().isEmLimpeza());
    }

    @Test
    void checkoutDigitalSemPagamentoMostraSaldoClaroEComCartaoConclui() {
        Reserva r = hospedada(406, DIA, DIA.plusDays(1));
        hotel.lancarConsumo(r.getId(), "Massagem relaxante", new BigDecimal("180.00"),
                "Spa", "Massoterapeuta", "Spa e Massagem", "massoterapeuta@imperialpalace.com");
        IllegalStateException semPagamento = assertThrows(IllegalStateException.class,
                () -> hotel.checkoutDigital(r.getId(), null, null, null, false, null, null));
        assertTrue(semPagamento.getMessage().contains("Saldo pendente"),
                "erro claro com o valor, não erro de cartão: " + semPagamento.getMessage());
        HotelService.CheckoutResult feito = hotel.checkoutDigital(r.getId(),
                "CARTAO", "4111111111111111", null, false, 5, "Ótimo!");
        assertEquals(Reserva.Status.CONCLUIDA, feito.reserva().getStatus());
        assertEquals(new BigDecimal("180.00"), feito.saldoPago());
    }

    @Test
    void checkinRecepcaoMarcaHospedada() {
        Reserva r = pagar(criar(405, DIA, DIA.plusDays(2)));
        Reserva feito = hotel.checkin(r.getId());
        assertTrue(feito.isCheckinRecepcaoFeito(), "a recepção marca a hospedagem");
        assertFalse(feito.isCheckinFeito(), "não é check-in online: não credita pontos");
        // Agora a equipe pode lançar consumo (hospedada via recepção).
        Reserva comConsumo = hotel.lancarConsumo(r.getId(), "Água", new BigDecimal("8.00"),
                "Recepção", "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com");
        assertEquals(new BigDecimal("8.00"), comConsumo.totalConsumos());
        // Repetir o check-in de recepção não quebra nada.
        assertTrue(hotel.checkin(r.getId()).isCheckinRecepcaoFeito());
    }

    // ---- história 2: upgrade / realocação ----

    @Test
    void realocacaoUpgradeComDiferenca() {
        Reserva r = pagar(criar(406, DIA.plusDays(5), DIA.plusDays(7)));
        assertEquals(new BigDecimal("1100.00"), r.totalAPagar(), "2 noites × 500 + 10%");
        String chaveAntiga = r.getChaveDigital();
        Reserva realocada = hotel.realocarReserva(r.getId(), 402, false, null,
                "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com");
        assertEquals(402, realocada.getQuartoNumero());
        // Diárias 780 × 2 = 1.560 (antes 1.000): +560 de diárias, +616 na conta (com taxa).
        assertEquals(new BigDecimal("1560.00"), realocada.totalDiarias());
        assertEquals(new BigDecimal("616.00"), realocada.getDiferencaPendente());
        assertEquals(new BigDecimal("1716.00"), realocada.totalAPagar());
        // Quarto novo = chave nova (a antiga não abre o quarto novo).
        org.junit.jupiter.api.Assertions.assertNotEquals(chaveAntiga, realocada.getChaveDigital());
        assertTrue(realocada.getChaveDigital().startsWith("IP-402-"));
        String chaveNova = realocada.getChaveDigital();
        assertTrue(hotel.disponibilidade(406, DIA.plusDays(5), DIA.plusDays(7)).disponivel(),
                "o quarto antigo volta livre (sem check-in)");
        assertFalse(hotel.quarto(406).orElseThrow().isEmLimpeza(), "sem check-in, não vai para limpeza");
        assertTrue(auditorias.findAllByOrderByQuandoDesc().stream()
                        .anyMatch(a -> "REALOCACAO".equals(a.getAcao())
                                && ("reserva:" + r.getId()).equals(a.getEntidade())),
                "a realocação fica na auditoria");
        // Pagar a diferença não gera nova chave e zera a pendência.
        Reserva paga = hotel.pagarCartao(r.getId(), "4111111111111111", 1);
        assertEquals(0, paga.getDiferencaPendente().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("1716.00"), paga.getValorPago());
        assertEquals(chaveNova, paga.getChaveDigital());
    }

    @Test
    void realocacaoHospedadoVaiParaLimpeza() {
        Reserva r = hospedada(406, DIA, DIA.plusDays(2));
        Reserva realocada = hotel.realocarReserva(r.getId(), 402, false, null,
                "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com");
        assertTrue(hotel.quarto(406).orElseThrow().isEmLimpeza(),
                "o quarto antigo vai para a fila da Governança");
        assertTrue(hotel.mapaQuartos().stream()
                        .filter(m -> (int) m.get("numero") == 402)
                        .findFirst().orElseThrow().get("ocupado").equals(true),
                "o quarto novo fica Ocupado");
        assertFalse(hotel.listarLimpezasPendentes().isEmpty());
        // Noites restantes qui+sex: diárias (780−500) + (936−600) = 616; na conta, 677,60 (com taxa).
        assertEquals(new BigDecimal("1716.00"), realocada.totalDiarias());
        assertEquals(new BigDecimal("677.60"), realocada.getDiferencaPendente());
    }

    @Test
    void realocacaoIsencaoSoGerenteGeral() {
        Reserva r = pagar(criar(406, DIA.plusDays(5), DIA.plusDays(7)));
        assertThrows(AcessoNegadoException.class, () ->
                hotel.realocarReserva(r.getId(), 402, true, "Ar-condicionado quebrou",
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
        Reserva isenta = hotel.realocarReserva(r.getId(), 402, true, "Ar-condicionado quebrou",
                "Gerente Geral", "Direção", "gerente.geral@imperialpalace.com");
        assertEquals(402, isenta.getQuartoNumero());
        assertEquals(0, isenta.getDiferencaPendente().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("1000.00"), isenta.totalDiarias(),
                "isenta: as diárias continuam as do quarto antigo");
        assertEquals(new BigDecimal("1100.00"), isenta.totalAPagar());
        assertTrue(auditorias.findAllByOrderByQuandoDesc().stream()
                        .anyMatch(a -> "REALOCACAO".equals(a.getAcao())
                                && a.getDetalhes().contains("isenta")),
                "a isenção fica registrada na auditoria");
    }

    @Test
    void realocacaoDowngradeViraCredito() {
        Reserva r = pagar(criar(402, DIA.plusDays(5), DIA.plusDays(7)));
        assertEquals(new BigDecimal("1716.00"), r.totalAPagar());
        Reserva realocada = hotel.realocarReserva(r.getId(), 406, false, null,
                "Gerente Geral", "Direção", "gerente.geral@imperialpalace.com");
        assertEquals(406, realocada.getQuartoNumero());
        assertEquals(new BigDecimal("1000.00"), realocada.totalDiarias());
        assertEquals(new BigDecimal("1100.00"), realocada.totalAPagar());
        assertEquals(0, realocada.getDiferencaPendente().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("616.00"), realocada.getCreditoAlteracao());
        assertEquals(new BigDecimal("0.00"), realocada.saldoRestante());
    }

    @Test
    void realocacaoRecusaQuartoOcupadoSemCapacidadeEManutencao() {
        pagar(criar(402, DIA.plusDays(5), DIA.plusDays(7)));
        Reserva r = pagar(criar(406, DIA.plusDays(5), DIA.plusDays(7)));
        assertThrows(IllegalStateException.class, () ->
                hotel.realocarReserva(r.getId(), 402, false, null,
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
        Reserva familia = pagar(criar(403, DIA.plusDays(5), DIA.plusDays(7), 5));
        assertThrows(IllegalArgumentException.class, () ->
                hotel.realocarReserva(familia.getId(), 402, false, null,
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
        assertThrows(IllegalArgumentException.class, () ->
                hotel.realocarReserva(r.getId(), 406, false, null,
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
        hotel.iniciarManutencao(405, "Governanta", "Governança",
                "governanta@imperialpalace.com", "Ar-condicionado quebrado");
        assertThrows(IllegalStateException.class, () ->
                hotel.realocarReserva(r.getId(), 405, false, null,
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
    }

    @Test
    void realocacaoNaoPodeEmReservaNaoPaga() {
        Reserva r = criar(406, DIA.plusDays(5), DIA.plusDays(7));
        assertThrows(IllegalStateException.class, () ->
                hotel.realocarReserva(r.getId(), 402, false, null,
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
        hotel.cancelarReserva(r.getId(), hospedeEmail, "Cliente");
        assertThrows(IllegalStateException.class, () ->
                hotel.realocarReserva(r.getId(), 402, false, null,
                        "Recepcionista", "Recepção e Reservas", "recepcionista@imperialpalace.com"));
    }

    @Test
    void realocacaoOpcoesSoLivresELimposComCapacidade() {
        Reserva familia = pagar(criar(403, DIA.plusDays(5), DIA.plusDays(7), 5));
        List<Map<String, Object>> opcoes = hotel.realocacaoOpcoes(familia.getId(),
                "Recepcionista", "Recepção e Reservas");
        // Só os Família (cap. 5) servem: são 13 no inventário, menos o
        // 403 atual = 12 opções (inclui 303 e 503; apoio 101/102 fora).
        assertEquals(12, opcoes.size());
        assertTrue(opcoes.stream().noneMatch(o -> (int) o.get("numero") == 403));
        assertTrue(opcoes.stream().noneMatch(o -> (int) o.get("numero") <= 102));
        assertTrue(opcoes.stream().anyMatch(o -> (int) o.get("numero") == 303));
        assertTrue(opcoes.stream().anyMatch(o -> (int) o.get("numero") == 503));
        assertTrue(opcoes.stream().allMatch(o -> (int) o.get("capacidade") >= 5));

        Reserva r = pagar(criar(406, DIA.plusDays(5), DIA.plusDays(7)));
        List<Map<String, Object>> opcoes2 = hotel.realocacaoOpcoes(r.getId(),
                "Recepcionista", "Recepção e Reservas");
        assertTrue(opcoes2.stream().anyMatch(o -> (int) o.get("numero") == 402));
        assertTrue(opcoes2.stream().noneMatch(o -> (int) o.get("numero") == 406));
        // Quarto ocupado no período e quarto em manutenção ficam fora.
        pagar(criar(402, DIA.plusDays(5), DIA.plusDays(7)));
        hotel.iniciarManutencao(405, "Governanta", "Governança",
                "governanta@imperialpalace.com", "Ar-condicionado quebrado");
        List<Map<String, Object>> opcoes3 = hotel.realocacaoOpcoes(r.getId(),
                "Recepcionista", "Recepção e Reservas");
        assertTrue(opcoes3.stream().noneMatch(o -> (int) o.get("numero") == 402));
        assertTrue(opcoes3.stream().noneMatch(o -> (int) o.get("numero") == 405));
        assertThrows(AcessoNegadoException.class, () ->
                hotel.realocacaoOpcoes(r.getId(), "Governanta", "Governança"));
    }

    // ---- história 3: precificação dinâmica e cupons ----

    @Test
    void precoPorNoiteFimDeSemana() {
        List<Map<String, Object>> noites = hotel.precosNoite(402, DIA, DIA.plusDays(3));
        assertEquals(3, noites.size());
        assertEquals(new BigDecimal("780.00"), noites.get(0).get("valor"), "quinta na tarifa base");
        assertEquals(new BigDecimal("936.00"), noites.get(1).get("valor"), "sexta a 1,2×");
        assertEquals(new BigDecimal("936.00"), noites.get(2).get("valor"), "sábado a 1,2×");
        assertEquals(false, noites.get(0).get("fimDeSemana"));
        assertEquals(true, noites.get(1).get("fimDeSemana"));
        assertEquals(true, noites.get(2).get("fimDeSemana"));
        Reserva r = criar(402, DIA, DIA.plusDays(3));
        assertEquals(new BigDecimal("2652.00"), r.totalDiarias(), "780 + 936 + 936");
        assertEquals(3, r.getPrecosNoite().size());
        assertThrows(IllegalArgumentException.class, () -> hotel.precosNoite(999, DIA, DIA.plusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> hotel.precosNoite(402, DIA.plusDays(2), DIA));
    }

    @Test
    void cupomBemvindo10Aplica10PorCentoEContaUsoNoPagamento() {
        HotelService.ValidacaoCupom v = hotel.validarCupom("BEMVINDO10", new BigDecimal("1500.00"));
        assertTrue(v.valido());
        assertEquals(new BigDecimal("150.00"), v.desconto());
        assertTrue(hotel.validarCupom("bemvindo10", new BigDecimal("1500.00")).valido(),
                "o código não diferencia maiúsculas/minúsculas");
        Reserva r = hotel.criarReserva(402, "Hóspede Teste", DIA, DIA.plusDays(2),
                hospedeEmail, null, 0, 2, false, false, false, "BEMVINDO10");
        // Diárias 1.716 − 171,60 (10%) = 1.544,40 + taxa 154,44 = 1.698,84.
        assertEquals(new BigDecimal("171.60"), r.getDescontoCupom());
        assertEquals("BEMVINDO10", r.getCupomCodigo());
        assertEquals(new BigDecimal("1698.84"), r.totalAPagar());
        assertEquals(0, cupons.findByCodigoIgnoreCase("BEMVINDO10").orElseThrow().getUsos(),
                "o uso só conta no pagamento, não na criação");
        pagar(r);
        assertEquals(1, cupons.findByCodigoIgnoreCase("BEMVINDO10").orElseThrow().getUsos());
        Reserva r2 = hotel.criarReserva(402, "Hóspede Teste", DIA.plusDays(5), DIA.plusDays(7),
                hospedeEmail, null, 0, 2, false, false, false, "BEMVINDO10");
        pagar(r2);
        assertEquals(2, cupons.findByCodigoIgnoreCase("BEMVINDO10").orElseThrow().getUsos());
    }

    @Test
    void cupomExpiradoEInexistenteRejeitados() {
        HotelService.ValidacaoCupom inexistente = hotel.validarCupom("NAOEXISTE", new BigDecimal("1500.00"));
        assertFalse(inexistente.valido());
        assertTrue(inexistente.mensagem().contains("não encontrado"));
        assertEquals(0, inexistente.desconto().compareTo(BigDecimal.ZERO));
        Cupom expirado = hotel.criarCupom("Gerente Geral", "gerente.geral@imperialpalace.com",
                novoCupom("EXPIRADO10", "PERCENTUAL", new BigDecimal("10"),
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 5), null, BigDecimal.ZERO));
        assertTrue(expirado.getId() != null);
        HotelService.ValidacaoCupom v = hotel.validarCupom("EXPIRADO10", new BigDecimal("1500.00"));
        assertFalse(v.valido());
        assertTrue(v.mensagem().contains("expirou"));
        assertThrows(IllegalArgumentException.class, () ->
                hotel.criarReserva(402, "Hóspede Teste", DIA, DIA.plusDays(2),
                        hospedeEmail, null, 0, 2, false, false, false, "EXPIRADO10"));
        assertThrows(IllegalArgumentException.class, () ->
                hotel.criarReserva(402, "Hóspede Teste", DIA, DIA.plusDays(2),
                        hospedeEmail, null, 0, 2, false, false, false, "NAOEXISTE"));
    }

    @Test
    void cupomMinimoELimiteDeUsos() {
        hotel.criarCupom("Gerente Geral", "gerente.geral@imperialpalace.com",
                novoCupom("FIXO100", "FIXO", new BigDecimal("100"),
                        DIA, DIA.plusDays(30), 1, new BigDecimal("2000")));
        HotelService.ValidacaoCupom abaixo = hotel.validarCupom("FIXO100", new BigDecimal("1500.00"));
        assertFalse(abaixo.valido());
        assertTrue(abaixo.mensagem().contains("pelo menos"));
        HotelService.ValidacaoCupom ok = hotel.validarCupom("FIXO100", new BigDecimal("2500.00"));
        assertTrue(ok.valido());
        assertEquals(new BigDecimal("100.00"), ok.desconto());
        // 403 × 2 noites (qui 950 + sex 1.140 = 2.090) passa do mínimo.
        Reserva r = hotel.criarReserva(403, "Hóspede Teste", DIA, DIA.plusDays(2),
                hospedeEmail, null, 0, 2, false, false, false, "FIXO100");
        assertEquals(new BigDecimal("100.00"), r.getDescontoCupom());
        pagar(r);
        HotelService.ValidacaoCupom esgotado = hotel.validarCupom("FIXO100", new BigDecimal("2500.00"));
        assertFalse(esgotado.valido());
        assertTrue(esgotado.mensagem().contains("limite de usos"));
    }

    @Test
    void cupomCrudSoGerenteGeral() {
        assertThrows(AcessoNegadoException.class, () ->
                hotel.criarCupom("Recepcionista", "recepcionista@imperialpalace.com",
                        novoCupom("TESTE20", "PERCENTUAL", new BigDecimal("20"),
                                DIA, DIA.plusDays(30), null, BigDecimal.ZERO)));
        assertThrows(AcessoNegadoException.class, () -> hotel.listarCupons("Recepcionista"));
        Cupom criado = hotel.criarCupom("Gerente Geral", "gerente.geral@imperialpalace.com",
                novoCupom("TESTE20", "PERCENTUAL", new BigDecimal("20"),
                        DIA, DIA.plusDays(30), null, BigDecimal.ZERO));
        assertEquals("TESTE20", criado.getCodigo());
        assertThrows(IllegalArgumentException.class, () ->
                hotel.criarCupom("Gerente Geral", "gerente.geral@imperialpalace.com",
                        novoCupom("teste20", "PERCENTUAL", new BigDecimal("20"),
                                DIA, DIA.plusDays(30), null, BigDecimal.ZERO)));
        Cupom dadosDesativado = novoCupom("TESTE20", "PERCENTUAL", new BigDecimal("25"),
                DIA, DIA.plusDays(30), null, BigDecimal.ZERO);
        dadosDesativado.setAtivo(false);
        Cupom desativado = hotel.atualizarCupom("Gerente Geral", "gerente.geral@imperialpalace.com",
                criado.getId(), dadosDesativado);
        assertEquals(new BigDecimal("25.00"), desativado.getValor());
        assertFalse(desativado.isAtivo());
        HotelService.ValidacaoCupom v = hotel.validarCupom("TESTE20", new BigDecimal("1500.00"));
        assertFalse(v.valido());
        assertTrue(v.mensagem().contains("desativado"));
        assertThrows(AcessoNegadoException.class, () ->
                hotel.removerCupom("Recepcionista", "recepcionista@imperialpalace.com", criado.getId()));
        hotel.removerCupom("Gerente Geral", "gerente.geral@imperialpalace.com", criado.getId());
        assertTrue(cupons.findByCodigoIgnoreCase("TESTE20").isEmpty());
    }

    @Test
    void precificacaoSoGerenteGeralEDesligaFimDeSemana() {
        assertThrows(AcessoNegadoException.class, () ->
                hotel.salvarPrecificacao("Recepcionista", "recepcionista@imperialpalace.com",
                        true, new BigDecimal("1.50"), List.of()));
        Map<String, Object> padrao = hotel.precificacao();
        assertEquals(true, padrao.get("fimSemanaAtivo"));
        assertEquals(new BigDecimal("1.20"), padrao.get("multiplicadorFimSemana"));
        hotel.salvarPrecificacao("Gerente Geral", "gerente.geral@imperialpalace.com",
                true, new BigDecimal("1.50"), List.of());
        assertEquals(new BigDecimal("1170.00"),
                hotel.precosNoite(402, DIA, DIA.plusDays(2)).get(1).get("valor"),
                "sexta a 1,5×: 780 × 1,5");
        hotel.salvarPrecificacao("Gerente Geral", "gerente.geral@imperialpalace.com",
                false, new BigDecimal("1.20"), List.of());
        assertEquals(new BigDecimal("780.00"),
                hotel.precosNoite(402, DIA, DIA.plusDays(2)).get(1).get("valor"),
                "fim de semana desligado: sexta na tarifa base");
        assertThrows(IllegalArgumentException.class, () ->
                hotel.salvarPrecificacao("Gerente Geral", "gerente.geral@imperialpalace.com",
                        true, new BigDecimal("0.50"), List.of()));
        assertThrows(IllegalArgumentException.class, () ->
                hotel.salvarPrecificacao("Gerente Geral", "gerente.geral@imperialpalace.com",
                        true, new BigDecimal("3.50"), List.of()));
    }

    @Test
    void temporadaAplicaMultiplicadorEMaximoComFimDeSemana() {
        com.imperialpalace.model.Temporada natal = new com.imperialpalace.model.Temporada();
        natal.setNome("Natal");
        natal.setInicio(LocalDate.of(2026, 12, 20));
        natal.setFim(LocalDate.of(2026, 12, 26));
        natal.setMultiplicador(new BigDecimal("1.50"));
        hotel.salvarPrecificacao("Gerente Geral", "gerente.geral@imperialpalace.com",
                true, new BigDecimal("1.20"), List.of(natal));
        List<Map<String, Object>> noites = hotel.precosNoite(402,
                LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22));
        assertEquals(new BigDecimal("1170.00"), noites.get(0).get("valor"), "domingo de Natal a 1,5×");
        assertEquals(new BigDecimal("1170.00"), noites.get(1).get("valor"), "segunda de Natal a 1,5×");
        assertEquals("Natal", noites.get(0).get("temporada"));
        // Sexta 25/12 cai na temporada (1,5×) e no fim de semana (1,2×): vale o maior, não a soma.
        List<Map<String, Object>> sexta = hotel.precosNoite(402,
                LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26));
        assertEquals(new BigDecimal("1170.00"), sexta.get(0).get("valor"));
        assertEquals(1, ((List<?>) hotel.precificacao().get("temporadas")).size());
        assertThrows(IllegalArgumentException.class, () -> {
            com.imperialpalace.model.Temporada invalida = new com.imperialpalace.model.Temporada();
            invalida.setNome("Errada");
            invalida.setInicio(LocalDate.of(2026, 12, 26));
            invalida.setFim(LocalDate.of(2026, 12, 20));
            invalida.setMultiplicador(new BigDecimal("1.50"));
            hotel.salvarPrecificacao("Gerente Geral", "gerente.geral@imperialpalace.com",
                    true, new BigDecimal("1.20"), List.of(invalida));
        });
    }
}
