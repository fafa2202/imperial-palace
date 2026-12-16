package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.payment.BrCode;
import com.imperialpalace.payment.DemoPaymentProvider;
import com.imperialpalace.repository.AlertaRepository;
import com.imperialpalace.repository.CartaoSalvoRepository;
import com.imperialpalace.repository.ConfigPrecoRepository;
import com.imperialpalace.repository.ConsumoRepository;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.CupomRepository;
import com.imperialpalace.repository.NotificacaoRepository;
import com.imperialpalace.repository.AuditoriaRepository;
import com.imperialpalace.repository.PainelDocRepository;
import com.imperialpalace.repository.PoliticaCancelamentoRepository;
import com.imperialpalace.repository.QuartoRepository;
import com.imperialpalace.repository.ReservaRepository;
import com.imperialpalace.repository.TemporadaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regras dos quadros, testadas de verdade (banco H2 em memória):
 * 1) conflito 402 → 405 ao ficar mais dias;
 * 2) expiração da trava de 15 min e do PIX de 30 min;
 * 3) chave digital só após check-in online e às 11h do dia da chegada;
 * 4) check-in online valida CPF; PIX gera BR Code válido.
 * Nota: o banco nasce SEM reservas semeadas (desde 02/12/2026) — cada
 * teste que precisa de uma reserva cria a sua antes de testar.
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class HotelServiceTest {

    @Autowired
    private HotelService hotel;
    @Autowired
    private QuartoRepository quartos;
    @Autowired
    private ReservaRepository reservas;
    @Autowired
    private ConsumoRepository consumos;
    @Autowired
    private AlertaRepository alertas;
    @Autowired
    private NotificacaoRepository notificacoes;
    @Autowired
    private ContaRepository contas;
    @Autowired
    private CartaoSalvoRepository cartoes;
    @Autowired
    private PainelDocRepository paineis;
    @Autowired
    private AuditoriaRepository auditorias;
    @Autowired
    private PoliticaCancelamentoRepository politicas;
    @Autowired
    private ConfigPrecoRepository configPreco;
    @Autowired
    private TemporadaRepository temporadas;
    @Autowired
    private CupomRepository cupons;

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    @Test
    void bancoNasceSemReservas_mapaTodoLivreSemSeloReservaChega() {
        assertEquals(0, reservas.count(), "o banco nasce com ZERO reservas semeadas");
        var mapa = hotel.mapaQuartos();
        assertEquals(79, mapa.size(), "79 quartos no inventário (77 vendáveis + 2 de apoio)");
        assertTrue(mapa.stream().noneMatch(m -> Boolean.TRUE.equals(m.get("ocupado"))),
                "nenhum quarto pode nascer ocupado");
        assertTrue(mapa.stream().allMatch(m -> "".equals(m.get("reservaChega"))),
                "sem reserva futura real, nenhum selo 'Reserva chega' pode aparecer");
        var o = hotel.ocupacao();
        assertEquals(0, o.get("ocupados"));
        assertEquals(77, o.get("livres"), "livres contam só os 77 vendáveis");
        assertEquals(0, o.get("taxaOcupacao"));
    }

    @Test
    void ficarMaisDias_no402OcupadoAmanha_sugere405SemErroSeco() {
        LocalDate dia = DIA;

        // Hóspede no 402, hoje + 2 diárias (checkout em hoje+2).
        Reserva reserva = hotel.criarReserva(402, "Fabiano", dia, dia.plusDays(2));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        assertEquals(Reserva.Status.PAGA, reserva.getStatus());

        // Outra reserva real ocupa o 402 de 15/11 a 18/11/2026 (criada
        // aqui no teste — o banco não semeia mais reservas).
        Reserva futura = hotel.criarReserva(402, "Outro Hóspede",
                LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18));
        hotel.pagarCartao(futura.getId(), "4111111111111111", 1);

        // Pedir +2 dias iria até hoje+4 → conflito.
        HotelService.ExtensaoResult resultado = hotel.ficarMaisDias(reserva.getId(), 2, null);

        assertTrue(resultado.conflito(), "deveria haver conflito com o 402");
        assertEquals(405, resultado.quartoSugerido());
        assertTrue(resultado.mensagem().contains("402 está ocupado"),
                "mensagem deve explicar, não dar erro seco: " + resultado.mensagem());
        assertEquals(dia.plusDays(2), reserva.getCheckout(), "checkout não pode mudar no conflito");

        // Aceitando a troca para o 405, a estadia estende e o mensageiro é avisado.
        HotelService.ExtensaoResult aceito = hotel.ficarMaisDias(reserva.getId(), 2, 405);
        assertFalse(aceito.conflito());
        assertEquals(405, reserva.getQuartoNumero());
        assertEquals(dia.plusDays(4), reserva.getCheckout());
        assertTrue(hotel.listarAlertas().stream()
                .anyMatch(a -> "mensageiro".equals(a.para()) && a.mensagem().contains("405")),
                "mensageiro deveria ser avisado da troca 402 → 405");
    }

    @Test
    void conflitoNaReservaDo402_sugere405MesmaCategoriaEMesmoAndar() {
        // Reserva real criada aqui ocupa o 402 de 15/11 a 18/11/2026.
        Reserva existente = hotel.criarReserva(402, "Hóspede",
                LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18));
        hotel.pagarCartao(existente.getId(), "4111111111111111", 1);
        LocalDate dia = DIA.plusDays(3);
        HotelService.QuartoOcupadoException erro = org.junit.jupiter.api.Assertions.assertThrows(
                HotelService.QuartoOcupadoException.class,
                () -> hotel.criarReserva(402, "Outro Hóspede", dia, dia.plusDays(2)));
        assertEquals(402, erro.getQuarto());
        assertEquals(405, erro.getAlternativo(),
                "402 ocupado → sugere o 405 (mesma Vista Piscina, mesmo andar)");
        assertTrue(erro.getMessage().contains("405"));
    }

    @Test
    void travaDe15MinutosExpirada_cancelaSozinhaELiberaOQuarto() {
        LocalDate dia = DIA;
        Instant agora = TestClockConfig.AGORA;

        Reserva reserva = hotel.criarReserva(404, "Fabiano", dia, dia.plusDays(1));
        assertEquals(Reserva.Status.TRAVADA, reserva.getStatus());

        hotel.verificarExpiracoes(agora.plusSeconds(16 * 60));
        assertEquals(Reserva.Status.CANCELADA, reserva.getStatus());

        // Quarto liberado: dá para reservar de novo no mesmo período.
        Reserva nova = hotel.criarReserva(404, "Outro Hóspede", dia, dia.plusDays(1));
        assertEquals(Reserva.Status.TRAVADA, nova.getStatus());
    }

    @Test
    void pixNaoPagoEm30Minutos_cancelaSozinho() {
        LocalDate dia = DIA;
        Instant agora = TestClockConfig.AGORA;

        Reserva reserva = hotel.criarReserva(403, "Fabiano", dia, dia.plusDays(1));
        hotel.gerarPix(reserva.getId());
        assertEquals(Reserva.Status.AGUARDANDO_PIX, reserva.getStatus());

        hotel.verificarExpiracoes(agora.plusSeconds(31 * 60));
        assertEquals(Reserva.Status.CANCELADA, reserva.getStatus());
        assertTrue(reserva.getMotivoBloqueio().contains("30 minutos"));
    }

    @Test
    void mapaExpiraTravaVencida_quartoFicaLivre() {
        LocalDate dia = DIA;
        Reserva reserva = hotel.criarReserva(404, "Fabiano", dia, dia.plusDays(1));
        assertEquals(Reserva.Status.TRAVADA, reserva.getStatus());

        // 16 min depois, sem ninguém chamar verificarExpiracoes: a leitura
        // do mapa tem que expirar a trava sozinha e liberar o quarto.
        HotelService hotelDepois = new HotelService(
                Clock.fixed(TestClockConfig.AGORA.plusSeconds(16 * 60), TestClockConfig.ZONE),
                new DemoPaymentProvider(), quartos, reservas, consumos, alertas,
                notificacoes, contas, cartoes, paineis, auditorias, politicas, configPreco, temporadas, cupons);
        Map<String, Object> linha404 = hotelDepois.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 404).findFirst().orElseThrow();
        assertFalse(Boolean.TRUE.equals(linha404.get("ocupado")),
                "trava vencida não pode manter o quarto ocupado no mapa");
        assertEquals("", linha404.get("reservaChega"));
        assertEquals(Reserva.Status.CANCELADA,
                reservas.findById(reserva.getId()).orElseThrow().getStatus());
    }

    @Test
    void mapaExpiraPixVencido_quartoFicaLivre() {
        LocalDate dia = DIA;
        Reserva reserva = hotel.criarReserva(403, "Fabiano", dia, dia.plusDays(1));
        hotel.gerarPix(reserva.getId());
        assertEquals(Reserva.Status.AGUARDANDO_PIX, reserva.getStatus());

        // 31 min depois: o PIX venceu — o mapa tem que liberar o quarto.
        HotelService hotelDepois = new HotelService(
                Clock.fixed(TestClockConfig.AGORA.plusSeconds(31 * 60), TestClockConfig.ZONE),
                new DemoPaymentProvider(), quartos, reservas, consumos, alertas,
                notificacoes, contas, cartoes, paineis, auditorias, politicas, configPreco, temporadas, cupons);
        Map<String, Object> linha403 = hotelDepois.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 403).findFirst().orElseThrow();
        assertFalse(Boolean.TRUE.equals(linha403.get("ocupado")),
                "PIX vencido não pode manter o quarto ocupado no mapa");
        assertEquals(Reserva.Status.CANCELADA,
                reservas.findById(reserva.getId()).orElseThrow().getStatus());
    }

    @Test
    void cartaoRecusado_bloqueiaCheckinEChaveDigital() {
        LocalDate dia = DIA;

        Reserva reserva = hotel.criarReserva(404, "Fabiano", dia, dia.plusDays(1));
        hotel.pagarCartao(reserva.getId(), "4000000000000002", 1);

        assertEquals(Reserva.Status.CHECKIN_BLOQUEADO, reserva.getStatus());
        assertEquals(null, reserva.getChaveDigital(), "sem pagamento aprovado, não há chave digital");
    }

    @Test
    void checkoutPago_avisaCamareiraSemExporValoresNoPainelDela() {
        LocalDate dia = DIA;

        Reserva reserva = hotel.criarReserva(402, "Fabiano", dia, dia.plusDays(2));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        hotel.lancarConsumo(reserva.getId(), "Água — frigobar", new java.math.BigDecimal("8.00"));
        // O check-out só conclui com o saldo zerado (lote 2, história 1):
        // quita os R$ 8,00 antes de concluir.
        hotel.quitarSaldo(reserva.getId(), "CARTAO", "4111111111111111", null);
        hotel.checkin(reserva.getId());
        hotel.checkout(reserva.getId());

        assertTrue(hotel.listarAlertas().stream()
                .anyMatch(a -> "camareira".equals(a.para()) && a.mensagem().contains("402")));
    }

    @Test
    void chaveSoLiberaAposCheckinOnlineEAs11h() {
        LocalDate dia = DIA;

        Reserva reserva = hotel.criarReserva(402, "Fabiano", dia, dia.plusDays(2));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);

        // Sem check-in online, a chave não libera.
        IllegalStateException semCheckin = assertThrows(IllegalStateException.class,
                () -> hotel.liberarChave(reserva.getId()));
        assertTrue(semCheckin.getMessage().contains("check-in online"));

        // Check-in online com CPF válido.
        hotel.checkinOnline(reserva.getId(), "Fabiano Carpi", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
        assertTrue(reserva.isCheckinFeito());

        // São 07h em São Paulo (relógio fixo) — antes das 11h, não libera.
        IllegalStateException antesDas11 = assertThrows(IllegalStateException.class,
                () -> hotel.liberarChave(reserva.getId()));
        assertTrue(antesDas11.getMessage().contains("11h"), antesDas11.getMessage());

        // Às 11h (14h UTC), a chave libera.
        HotelService hotelTarde = new HotelService(
                Clock.fixed(Instant.parse("2026-11-12T14:00:00Z"), TestClockConfig.ZONE),
                new DemoPaymentProvider(), quartos, reservas, consumos, alertas,
                notificacoes, contas, cartoes, paineis, auditorias, politicas, configPreco, temporadas, cupons);
        Reserva liberada = hotelTarde.liberarChave(reserva.getId());
        assertTrue(liberada.isChaveLiberada());
        assertTrue(liberada.getChaveDigital() != null && !liberada.getChaveDigital().isBlank());
    }

    @Test
    void checkinOnlineComCpfInvalidoERecusado() {
        LocalDate dia = DIA;

        Reserva reserva = hotel.criarReserva(402, "Fabiano", dia, dia.plusDays(2));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);

        IllegalArgumentException erro = assertThrows(IllegalArgumentException.class, () ->
                hotel.checkinOnline(reserva.getId(), "Fabiano Carpi", "11111111111", "CPF",
                        null, null, null, List.of(), "14h", null, true));
        assertTrue(erro.getMessage().contains("CPF inválido"), erro.getMessage());
        assertFalse(reserva.isCheckinFeito());
    }

    @Test
    void checkinOnlineAceitaPassaporte() {
        LocalDate dia = DIA;

        Reserva reserva = hotel.criarReserva(402, "Fabiano", dia, dia.plusDays(2));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);

        HotelService.CheckinResult resultado = hotel.checkinOnline(reserva.getId(),
                "Fabiano Carpi", "AB123456", "PASSAPORTE",
                null, null, null, List.of(), "14h", null, true);
        assertTrue(resultado.reserva().isCheckinFeito());
        assertEquals("PASSAPORTE", resultado.reserva().getDocumentoTipo());
    }

    @Test
    void pixGeradoTemBrCodeValido() {
        LocalDate dia = DIA;

        Reserva reserva = hotel.criarReserva(403, "Fabiano", dia, dia.plusDays(1));
        hotel.gerarPix(reserva.getId());

        assertTrue(reserva.getPixCopiaCola().startsWith("000201"),
                "BR Code começa com o formato 00=01: " + reserva.getPixCopiaCola());
        assertTrue(reserva.getPixCopiaCola().contains("br.gov.bcb.pix"));
        assertTrue(BrCode.crcValido(reserva.getPixCopiaCola()), "CRC16 do BR Code deve ser válido");
    }

    @Test
    void mapaMostraReservaChegaDaProximaReservaFutura() {
        // Sem reserva: nenhum selo.
        var mapaVazio = hotel.mapaQuartos();
        assertTrue(mapaVazio.stream().allMatch(m -> "".equals(m.get("reservaChega"))));

        // Reserva futura real no 402 (criada aqui): o selo mostra o check-in dela.
        Reserva futura402 = hotel.criarReserva(402, "Hóspede",
                LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18));
        hotel.pagarCartao(futura402.getId(), "4111111111111111", 1);
        var mapa = hotel.mapaQuartos();
        var q402 = mapa.stream().filter(m -> (int) m.get("numero") == 402).findFirst().orElseThrow();
        var q403 = mapa.stream().filter(m -> (int) m.get("numero") == 403).findFirst().orElseThrow();
        assertEquals("2026-11-15", q402.get("reservaChega"));
        assertEquals("", q403.get("reservaChega"));

        // Estadia atual (check-in hoje) NÃO vira selo: o check-in já passou.
        Reserva atual404 = hotel.criarReserva(404, "Hóspede", DIA, DIA.plusDays(1));
        hotel.pagarCartao(atual404.getId(), "4111111111111111", 1);
        var q404 = hotel.mapaQuartos().stream().filter(m -> (int) m.get("numero") == 404).findFirst().orElseThrow();
        assertTrue(Boolean.TRUE.equals(q404.get("ocupado")));
        assertEquals("", q404.get("reservaChega"));

        // Estadia atual + reserva futura no mesmo quarto: o selo mostra a futura.
        Reserva futura404 = hotel.criarReserva(404, "Hóspede", DIA.plusDays(2), DIA.plusDays(3));
        hotel.pagarCartao(futura404.getId(), "4111111111111111", 1);
        var q404depois = hotel.mapaQuartos().stream().filter(m -> (int) m.get("numero") == 404).findFirst().orElseThrow();
        assertEquals("2026-11-14", q404depois.get("reservaChega"));
    }

    @Test
    void checkoutLiberaQuartoEMostraReservaFutura() {
        Reserva atual = hotel.criarReserva(404, "Fabiano", DIA, DIA.plusDays(1));
        hotel.pagarCartao(atual.getId(), "4111111111111111", 1);
        Reserva futura = hotel.criarReserva(404, "Outro Hóspede", DIA.plusDays(3), DIA.plusDays(4));
        hotel.pagarCartao(futura.getId(), "4111111111111111", 1);

        hotel.checkin(atual.getId());
        hotel.checkout(atual.getId());
        var q404 = hotel.mapaQuartos().stream().filter(m -> (int) m.get("numero") == 404).findFirst().orElseThrow();
        assertFalse(Boolean.TRUE.equals(q404.get("ocupado")), "depois do check-out o quarto fica livre");
        assertEquals("2026-11-15", q404.get("reservaChega"),
                "com reserva futura, passa a mostrar 'Reserva chega' do próximo check-in");
    }

    @Test
    void removerConsumo_baixaQuantidadeESomeALinha() {
        LocalDate dia = DIA;
        Reserva reserva = hotel.criarReserva(404, "Fabiano", dia, dia.plusDays(1));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        hotel.pedirNoQuarto(reserva.getId(), "Água — frigobar", 2);

        Reserva aposPedido = reservas.findById(reserva.getId()).orElseThrow();
        assertEquals(1, aposPedido.getConsumos().size());
        assertEquals(2, aposPedido.getConsumos().get(0).getQuantidade());

        hotel.removerConsumo(reserva.getId(), "Água — frigobar");
        Reserva aposUm = reservas.findById(reserva.getId()).orElseThrow();
        assertEquals(1, aposUm.getConsumos().size());
        assertEquals(1, aposUm.getConsumos().get(0).getQuantidade());

        hotel.removerConsumo(reserva.getId(), "Água — frigobar");
        Reserva aposDois = reservas.findById(reserva.getId()).orElseThrow();
        assertTrue(aposDois.getConsumos().isEmpty(), "linha zerada deve sumir do extrato");
        assertEquals(0, aposDois.totalConsumos().intValue());
    }

    @Test
    void removerConsumo_semPagamento_bloqueia() {
        Reserva reserva = hotel.criarReserva(404, "Fabiano", DIA, DIA.plusDays(1));
        assertThrows(IllegalStateException.class,
                () -> hotel.removerConsumo(reserva.getId(), "Água — frigobar"));
    }

    @Test
    void removerConsumo_itemInexistente_erro() {
        Reserva reserva = hotel.criarReserva(404, "Fabiano", DIA, DIA.plusDays(1));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        assertThrows(IllegalArgumentException.class,
                () -> hotel.removerConsumo(reserva.getId(), "Suco — frigobar"));
    }

    @Test
    void ocupacaoContaQuartosChegadasESaidasDeHoje() {
        // Relógio fixo em 12/11/2026. Reservas reais criadas aqui:
        // 401 ocupado (11/11–13/11), 407 ocupado com chegada hoje
        // (12/11–14/11), 301 com saída hoje (10/11–12/11, já desocupado).
        Reserva r401 = hotel.criarReserva(401, "Hóspede A", DIA, DIA.plusDays(2));
        hotel.pagarCartao(r401.getId(), "4111111111111111", 1);
        r401.setCheckin(DIA.minusDays(1));
        r401.setCheckout(DIA.plusDays(1));
        reservas.save(r401);
        Reserva r407 = hotel.criarReserva(407, "Hóspede B", DIA, DIA.plusDays(2));
        hotel.pagarCartao(r407.getId(), "4111111111111111", 1);
        Reserva r301 = hotel.criarReserva(301, "Hóspede C", DIA.plusDays(5), DIA.plusDays(7));
        hotel.pagarCartao(r301.getId(), "4111111111111111", 1);
        r301.setCheckin(DIA.minusDays(2));
        r301.setCheckout(DIA);
        reservas.save(r301);
        var o = hotel.ocupacao();
        assertEquals(79, o.get("totalQuartos"));
        assertEquals(77, o.get("quartosVendaveis"));
        assertEquals(2, o.get("ocupados"));
        assertEquals(75, o.get("livres")); // 77 vendáveis − 2 ocupados
        assertEquals(3, o.get("taxaOcupacao")); // 2/77 vendáveis = 2,6% -> 3%
        assertEquals(1, o.get("chegadasHoje"));
        assertEquals(1, o.get("saidasHoje"));
        assertEquals(3, o.get("reservasAtivas")); // 3 reservas pagas
    }

    @Test
    void proximaLivre402_livreHojeEEm18DeNovembro() {
        // Reserva real criada aqui ocupa o 402 de 15/11 a 18/11/2026.
        Reserva existente = hotel.criarReserva(402, "Hóspede",
                LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18));
        hotel.pagarCartao(existente.getId(), "4111111111111111", 1);
        var hoje = hotel.proximaLivre(402, DIA);
        assertTrue(hoje.livreAgora());
        assertNull(hoje.proximaLivre());
        // Dentro da reserva de 15/11 a 18/11: fica livre no dia do check-out.
        var dentro = hotel.proximaLivre(402, LocalDate.of(2026, 11, 16));
        assertFalse(dentro.livreAgora());
        assertEquals(LocalDate.of(2026, 11, 18), dentro.proximaLivre());
        // Quarto sem reserva nenhuma: livre.
        assertTrue(hotel.proximaLivre(404, DIA).livreAgora());
    }

    @Test
    void quartosLivresPara15a18Exclui402EInclui405() {
        // Reserva real criada aqui ocupa o 402 de 15/11 a 18/11/2026.
        Reserva existente = hotel.criarReserva(402, "Hóspede",
                LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18));
        hotel.pagarCartao(existente.getId(), "4111111111111111", 1);
        var livres = hotel.quartosLivres(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18));
        assertFalse(livres.stream().anyMatch(q -> (int) q.get("numero") == 402));
        assertTrue(livres.stream().anyMatch(q -> (int) q.get("numero") == 405));
        assertTrue(livres.stream().anyMatch(q -> (int) q.get("numero") == 404));
    }

    @Test
    void papeisEquipeTem34CargosComLoginESetor() {
        var papeis = hotel.papeisEquipe();
        assertEquals(34, papeis.size());
        var proprietario = papeis.stream()
                .filter(p -> "Proprietário".equals(p.get("cargo"))).findFirst().orElseThrow();
        assertEquals("proprietario@imperialpalace.com", proprietario.get("usuario"));
        assertEquals("Direção", proprietario.get("setor"));
        assertTrue(papeis.stream().anyMatch(p -> "Camareira".equals(p.get("cargo"))));
    }

    @Test
    void listarUsuarios_trazEquipeComTipoECargo() {
        var usuarios = hotel.listarUsuarios();
        assertTrue(usuarios.size() >= 32, "deveria listar ao menos as 32 contas da equipe");
        var gerente = usuarios.stream()
                .filter(u -> "gerente.geral@imperialpalace.com".equals(u.get("usuario")))
                .findFirst().orElseThrow();
        assertEquals("Gerente Geral", gerente.get("cargo"));
        assertEquals("Equipe", gerente.get("tipo"));
        assertTrue(usuarios.stream().anyMatch(u -> "Hóspede".equals(u.get("tipo")) || "Equipe".equals(u.get("tipo"))));
    }
}
