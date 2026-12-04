package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.auth.Usuario;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.AlertaRepository;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Histórias 2 e 3, testadas de verdade (banco H2 em memória, relógio fixo
 * em 12/11/2026):
 * 1) adicionais somam ao total (taxa de 10% só sobre as diárias);
 * 2) café é por pessoa, por diária; hóspedes acima da capacidade é erro;
 * 3) ao pagar, spa vai para o Spa e transfer/café para o Concierge;
 * 4) cancelar remove as tarefas e libera o quarto;
 * 5) alterar datas: conflito sugere outro quarto, mais caro gera diferença
 *    (pagável com cartão), mais barato vira crédito, depois do check-in
 *    o autoatendimento é bloqueado.
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class AdicionaisHistoriasTest {

    @Autowired
    private HotelService hotel;
    @Autowired
    private AuthService auth;
    @Autowired
    private ReservaRepository reservas;
    @Autowired
    private AlertaRepository alertas;
    @Autowired
    private ContaRepository contas;

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    // Sem conta demo de hóspede: cada teste cria a sua própria conta.
    private String hospedeEmail;

    @BeforeEach
    void criarHospede() {
        hospedeEmail = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Hóspede Teste", hospedeEmail, "senha123");
    }

    private Reserva criar(int quarto, LocalDate ci, LocalDate co, int hospedes,
                          boolean spa, boolean transfer, boolean cafe) {
        return hotel.criarReserva(quarto, "Hóspede Teste", ci, co,
                hospedeEmail, null, 0, hospedes, spa, transfer, cafe);
    }

    private Reserva pagar(Reserva r) {
        return hotel.pagarCartao(r.getId(), "4111111111111111", 1);
    }

    private void checkin(String reservaId) {
        hotel.checkinOnline(reservaId, "Hóspede Teste", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
    }

    private Usuario usuario(String email) {
        return auth.validarToken(auth.login(email, "imperial123")
                .orElseThrow().token()).orElseThrow();
    }

    // ---- história 2: totais ----

    @Test
    void totalComSpaETransfer_402duasNoites_2046() {
        Reserva r = criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, true, true, false);
        // Diárias 780 × 2 = 1560 + taxa 10% (156) + spa 150 + transfer 180.
        assertEquals(0, new BigDecimal("2046.00").compareTo(r.totalAPagar()),
                "total esperado R$ 2.046,00, veio " + r.totalAPagar());
        assertEquals(0, new BigDecimal("330.00").compareTo(r.totalAdicionais()));
        assertEquals(2, r.adicionais().size());
        assertEquals("Massagem / sessão de spa (50 min, 1 sessão)",
                r.adicionais().get(0).get("descricao"));
        assertEquals("Transfer aeroporto ↔ hotel (ida e volta)",
                r.adicionais().get(1).get("descricao"));
    }

    @Test
    void cafePorPessoaPorNoite_doisHospedesDuasNoites_180() {
        Reserva r = criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, true);
        // Café 45 × 2 pessoas × 2 noites = 180; total 1560 + 156 + 180 = 1896.
        assertEquals(0, new BigDecimal("180.00").compareTo(r.totalAdicionais()));
        assertEquals(0, new BigDecimal("1896.00").compareTo(r.totalAPagar()));
        assertEquals("Café da manhã no quarto × 2 pessoas × 2 noites",
                r.adicionais().get(0).get("descricao"));
    }

    @Test
    void cafePorPessoaPorNoite_tresHospedesTresNoites_405() {
        Reserva r = criar(403, DIA.plusDays(3), DIA.plusDays(6), 3, false, false, true);
        assertEquals(0, new BigDecimal("405.00").compareTo(r.totalAdicionais()));
        assertEquals("Café da manhã no quarto × 3 pessoas × 3 noites",
                r.adicionais().get(0).get("descricao"));
    }

    @Test
    void hospedesAcimaDaCapacidade_erro() {
        // 402 é Suíte Vista Piscina, capacidade 3.
        assertThrows(IllegalArgumentException.class,
                () -> criar(402, DIA.plusDays(3), DIA.plusDays(5), 4, false, false, false));
    }

    @Test
    void taxaNaoIncideSobreAdicionais() {
        Reserva r = criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, true, false, false);
        // Taxa só sobre as diárias: 1560 × 10% = 156 (não 1716 × 10%).
        assertEquals(0, new BigDecimal("156.00").compareTo(r.taxaServico()));
        assertEquals(0, new BigDecimal("1866.00").compareTo(r.totalAPagar()));
    }

    // ---- história 2: roteamento das tarefas ----

    @Test
    void tarefasAdicionais_spaParaSpa_transferECafeParaConcierge() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, true, true, true));
        var tarefasSpa = alertas.findByParaOrderByQuandoDesc("spa");
        assertEquals(1, tarefasSpa.size(), "a massagem vai para o Spa");
        assertTrue(tarefasSpa.get(0).getMensagem().contains("402"));
        assertTrue(tarefasSpa.get(0).getMensagem().contains(r.getId()));
        var tarefasConcierge = alertas.findByParaOrderByQuandoDesc("concierge");
        assertEquals(2, tarefasConcierge.size(), "transfer e café vão para o Concierge");
        assertTrue(tarefasConcierge.stream().anyMatch(a -> a.getMensagem().contains("Transfer")));
        assertTrue(tarefasConcierge.stream().anyMatch(a -> a.getMensagem().contains("Café da manhã")));

        Map<String, Object> painelConcierge = auth.meuPainel(usuario("concierge@imperialpalace.com"), hotel);
        assertEquals("concierge", painelConcierge.get("tipo"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> tarefas = (List<Map<String, String>>) painelConcierge.get("tarefas");
        assertTrue(tarefas.stream().anyMatch(t -> t.get("titulo").contains("Transfer")),
                "o Concierge vê o transfer no seu painel");

        Map<String, Object> painelSpa = auth.meuPainel(usuario("gerente.spa@imperialpalace.com"), hotel);
        assertEquals("spa", painelSpa.get("tipo"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> tarefasSpaPainel = (List<Map<String, String>>) painelSpa.get("tarefas");
        assertTrue(tarefasSpaPainel.stream().anyMatch(t -> t.get("titulo").contains("Massagem")),
                "o Gerente de Spa vê a massagem na agenda do spa");
    }

    @Test
    void cancelarReservaPaga_removeTarefasELiberaQuarto() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, true, true, false));
        assertEquals(2, alertas.findAll().size(), "spa + transfer geram 2 tarefas");
        hotel.cancelarReserva(r.getId());
        assertEquals(0, alertas.findAll().size(), "as tarefas dos adicionais somem ao cancelar");
        assertTrue(hotel.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 402)
                .noneMatch(m -> Boolean.TRUE.equals(m.get("ocupado"))),
                "o quarto fica livre na hora");
        assertEquals(0, hotel.ocupacao().get("ocupados"));
    }

    // ---- história 3a: consulta por código + e-mail ----

    @Test
    void consultarReserva_codigoEEmailCertos_mostraReserva() {
        Reserva r = criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false);
        Reserva vista = hotel.consultarReserva(r.getId(), hospedeEmail);
        assertEquals(r.getId(), vista.getId());
        assertEquals(402, vista.getQuartoNumero());
    }

    @Test
    void consultarReserva_emailErrado_ouCodigoErrado_mesmo404() {
        Reserva r = criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false);
        var erroEmail = assertThrows(com.imperialpalace.web.ReservaNaoEncontradaException.class,
                () -> hotel.consultarReserva(r.getId(), "outro@email.com"));
        var erroCodigo = assertThrows(com.imperialpalace.web.ReservaNaoEncontradaException.class,
                () -> hotel.consultarReserva("xxxxxx", hospedeEmail));
        assertEquals(erroEmail.getMessage(), erroCodigo.getMessage(),
                "código errado e e-mail errado devolvem o mesmo erro, sem revelar qual falhou");
    }

    // ---- história 3b: alterar datas ----

    @Test
    void alterarDatas_conflito_sugereOutroQuartoEaceitaTroca() {
        Reserva a = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false));
        pagar(criar(402, DIA.plusDays(6), DIA.plusDays(8), 2, false, false, false));
        HotelService.AlteracaoResult conflito = hotel.alterarDatas(
                a.getId(), DIA.plusDays(5), DIA.plusDays(7), null);
        assertTrue(conflito.conflito());
        assertEquals(405, conflito.quartoSugerido(), "o 405 é o alternativo do 402");
        HotelService.AlteracaoResult ok = hotel.alterarDatas(
                a.getId(), DIA.plusDays(5), DIA.plusDays(7), 405);
        assertFalse(ok.conflito());
        assertEquals(405, ok.reserva().getQuartoNumero());
        assertEquals(DIA.plusDays(5), ok.reserva().getCheckin());
        assertEquals(DIA.plusDays(7), ok.reserva().getCheckout());
        assertEquals(0, new BigDecimal("1716.00").compareTo(ok.novoTotal()),
                "mesma diária, mesmo total");
    }

    @Test
    void alterarDatas_maisCaro_geraDiferencaPagavelComCartao() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false));
        assertEquals(0, new BigDecimal("1716.00").compareTo(r.totalAPagar()));
        HotelService.AlteracaoResult res = hotel.alterarDatas(
                r.getId(), DIA.plusDays(3), DIA.plusDays(6), null);
        assertFalse(res.conflito());
        // 3 noites: 2340 + 234 = 2574; diferença 858.
        assertEquals(0, new BigDecimal("2574.00").compareTo(res.novoTotal()));
        assertEquals(0, new BigDecimal("858.00").compareTo(res.diferenca()));
        Reserva apos = hotel.pagarCartao(r.getId(), "4111111111111111", 1);
        assertEquals(0, BigDecimal.ZERO.compareTo(apos.getDiferencaPendente()));
        assertEquals(0, new BigDecimal("2574.00").compareTo(apos.getValorPago()));
        assertEquals("PAGA", apos.getStatus().name());
        assertTrue(apos.getChaveDigital() != null && !apos.getChaveDigital().isBlank(),
                "a chave digital continua a mesma — não é gerada outra");
    }

    @Test
    void alterarDatas_maisBarato_viraCreditoNoExtrato() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false));
        HotelService.AlteracaoResult res = hotel.alterarDatas(
                r.getId(), DIA.plusDays(3), DIA.plusDays(4), null);
        assertFalse(res.conflito());
        // 1 noite: 780 + 78 = 858; crédito 1716 − 858 = 858.
        assertEquals(0, new BigDecimal("858.00").compareTo(res.novoTotal()));
        assertEquals(0, new BigDecimal("-858.00").compareTo(res.diferenca()));
        assertEquals(0, new BigDecimal("858.00").compareTo(res.reserva().getCreditoAlteracao()));
        assertEquals(0, BigDecimal.ZERO.compareTo(res.reserva().saldoRestante()),
                "o crédito abate o saldo do check-out");
    }

    @Test
    void alterarDatas_comCafe_recalculaParaAsNovasNoites() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, true));
        assertEquals(0, new BigDecimal("1896.00").compareTo(r.totalAPagar()));
        HotelService.AlteracaoResult res = hotel.alterarDatas(
                r.getId(), DIA.plusDays(3), DIA.plusDays(6), null);
        // 3 noites: diárias 2340 + taxa 234 + café 45×2×3=270 → 2844; diferença 948.
        assertEquals(0, new BigDecimal("2844.00").compareTo(res.novoTotal()));
        assertEquals(0, new BigDecimal("948.00").compareTo(res.diferenca()));
        assertEquals("Café da manhã no quarto × 2 pessoas × 3 noites",
                res.reserva().adicionais().get(0).get("descricao"));
    }

    @Test
    void alterarDatas_dataPassada_erro() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false));
        assertThrows(IllegalArgumentException.class,
                () -> hotel.alterarDatas(r.getId(), DIA.minusDays(1), DIA.plusDays(2), null));
    }

    @Test
    void alterarDatas_aposCheckin_bloqueia() {
        Reserva r = pagar(criar(402, DIA, DIA.plusDays(2), 2, false, false, false));
        checkin(r.getId());
        assertThrows(IllegalStateException.class,
                () -> hotel.alterarDatas(r.getId(), DIA.plusDays(1), DIA.plusDays(3), null));
    }

    // ---- história 3c: cancelar reserva paga ----

    @Test
    void cancelarReservaPaga_liberaQuartoNaHora() {
        Reserva r = pagar(criar(402, DIA.plusDays(3), DIA.plusDays(5), 2, false, false, false));
        assertEquals(1, hotel.ocupacao().get("reservasAtivas"));
        hotel.cancelarReservaAutoatendimento(r.getId());
        assertEquals("CANCELADA", reservas.findById(r.getId()).orElseThrow().getStatus().name());
        assertEquals(0, hotel.ocupacao().get("ocupados"));
        assertEquals(0, hotel.ocupacao().get("reservasAtivas"));
        assertTrue(hotel.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 402)
                .noneMatch(m -> Boolean.TRUE.equals(m.get("ocupado"))));
    }

    @Test
    void cancelarAposCheckin_autoatendimentoBloqueia() {
        Reserva r = pagar(criar(402, DIA, DIA.plusDays(2), 2, false, false, false));
        checkin(r.getId());
        IllegalStateException erro = assertThrows(IllegalStateException.class,
                () -> hotel.cancelarReservaAutoatendimento(r.getId()));
        assertTrue(erro.getMessage().contains("Recepção"));
        assertEquals("PAGA", reservas.findById(r.getId()).orElseThrow().getStatus().name());
    }

    @Test
    void cancelarDepoisDoCheckin_estornaPontos() {
        auth.cadastroCliente("Hóspede Pontos", "pontos@email.com", "senha123");
        Reserva r = hotel.criarReserva(402, "Hóspede Pontos",
                DIA, DIA.plusDays(2), "pontos@email.com", null, 0, 2, false, false, false);
        hotel.pagarCartao(r.getId(), "4111111111111111", 1);
        checkin(r.getId());
        long pontos = contas.findById("pontos@email.com").orElseThrow().getPontos();
        assertTrue(pontos > 0, "o check-in creditou pontos");
        hotel.cancelarReserva(r.getId());
        assertEquals(0, contas.findById("pontos@email.com").orElseThrow().getPontos(),
                "cancelar depois do check-in estorna os pontos");
    }
}
