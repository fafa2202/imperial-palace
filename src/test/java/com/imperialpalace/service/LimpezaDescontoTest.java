package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Quarto;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.AlertaRepository;
import com.imperialpalace.repository.ContaRepository;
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
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Histórias da segunda revisão de qualidade (pagamento, check-in e limpeza, RBAC de
 * preço), testadas de verdade (banco H2 em memória, relógio fixo em
 * 12/11/2026):
 * 1) cartão recusado (0002) → CHECKIN_BLOQUEADO com mensagem para tentar
 *    outro cartão/PIX, e a retentativa com 4111 na MESMA reserva volta
 *    para PAGA com chave nova;
 * 2) check-in online e de recepção bloqueados antes da data da reserva;
 * 3) saldo pendente (consumo antes do check-in) aparece no resultado do
 *    check-in e pode ser quitado na hora;
 * 4) ciclo de limpeza: check-out coloca o quarto em "Aguardando Limpeza",
 *    bloqueia novas reservas imediatas (mas não as futuras), e só a
 *    Governança marca a limpeza como concluída — registrando quem e quando;
 * 5) desconto manual na diária: Gerente Geral 0–30%, demais lideranças no
 *    máximo 15%, e o preço com desconto vale no mapa e na reserva;
 * 6) criar quarto e mudar diária: só o Gerente Geral (403 para os outros).
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class LimpezaDescontoTest {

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

    private Reserva criar(int quarto, LocalDate ci, LocalDate co) {
        return hotel.criarReserva(quarto, "Hóspede Teste", ci, co, hospedeEmail, null, 0, 2, false, false, false);
    }

    private Reserva pagar(Reserva r) {
        return hotel.pagarCartao(r.getId(), "4111111111111111", 1);
    }

    private void checkin(String reservaId) {
        hotel.checkinOnline(reservaId, "Hóspede Teste", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
    }

    @Test
    void retentativaAposCartaoRecusadoVoltaParaPaga() {
        Reserva r = criar(402, DIA, DIA.plusDays(2));
        Reserva recusada = hotel.pagarCartao(r.getId(), "4000000000000002", 1);
        assertEquals(Reserva.Status.CHECKIN_BLOQUEADO, recusada.getStatus());
        assertTrue(recusada.getMotivoBloqueio().contains("outro cartão")
                || recusada.getMotivoBloqueio().contains("PIX"),
                "a mensagem de recusa tem que dizer para tentar outro cartão ou PIX: "
                        + recusada.getMotivoBloqueio());
        // A retentativa com o cartão que aprova, na MESMA reserva.
        Reserva paga = hotel.pagarCartao(r.getId(), "4111111111111111", 1);
        assertEquals(Reserva.Status.PAGA, paga.getStatus());
        assertFalse(paga.getChaveDigital() == null || paga.getChaveDigital().isBlank(),
                "a retentativa gera a chave digital");
        assertTrue(paga.getMotivoBloqueio() == null || paga.getMotivoBloqueio().isBlank(),
                "a retentativa limpa o motivo do bloqueio");
        // Comprovante: os campos que o QR codifica estão na reserva paga.
        // 402 × 2 noites (qui 780 + sex 936 = 1.716) + taxa 171,60 = 1.887,60.
        assertEquals(402, paga.getQuartoNumero());
        assertEquals(new BigDecimal("1887.60"), paga.totalGeral());
        assertEquals(new BigDecimal("1887.60"), paga.getValorPago());
        assertTrue(paga.getPagoCom().contains("1111"));
    }

    @Test
    void checkinBloqueadoAntesDaData() {
        Reserva futura = pagar(criar(402, DIA.plusDays(1), DIA.plusDays(3)));
        IllegalStateException online = assertThrows(IllegalStateException.class, () -> checkin(futura.getId()));
        assertTrue(online.getMessage().contains("13/11/2026"),
                "a mensagem mostra a data da chegada: " + online.getMessage());
        IllegalStateException recepcao = assertThrows(IllegalStateException.class,
                () -> hotel.checkin(futura.getId()));
        assertTrue(recepcao.getMessage().contains("13/11/2026"),
                "a recepção também é bloqueada antes da data: " + recepcao.getMessage());
        // No dia da chegada, o check-in passa.
        Reserva hoje = pagar(criar(405, DIA, DIA.plusDays(2)));
        checkin(hoje.getId());
        assertTrue(reservas.findById(hoje.getId()).orElseThrow().isCheckinFeito());
    }

    @Test
    void saldoPendenteNoCheckinPodeSerQuitadoNaHora() {
        Reserva r = pagar(criar(405, DIA, DIA.plusDays(2)));
        hotel.pedirNoQuarto(r.getId(), "Água — frigobar", 1);
        assertEquals(new BigDecimal("8.00"), reservas.findById(r.getId()).orElseThrow().saldoRestante());
        HotelService.CheckinResult resultado = hotel.checkinOnline(r.getId(), "Hóspede Teste",
                "52998224725", "CPF", null, null, null, List.of(), "14h", null, true);
        assertEquals(new BigDecimal("8.00"), resultado.saldoRestante());
        assertTrue(resultado.mensagem().contains("8,00"),
                "o check-in avisa o saldo: " + resultado.mensagem());
        Reserva quitada = hotel.quitarSaldo(r.getId(), "CARTAO", "4111111111111111", null);
        assertEquals(new BigDecimal("0.00"), quitada.saldoRestante());
        assertThrows(IllegalStateException.class,
                () -> hotel.quitarSaldo(r.getId(), "CARTAO", "4111111111111111", null),
                "sem saldo, quitar de novo é erro");
    }

    @Test
    void cicloDeLimpezaCompleto() {
        Reserva r = pagar(criar(402, DIA, DIA.plusDays(2)));
        checkin(r.getId());
        hotel.checkoutDigital(r.getId(), "CARTAO", "4111111111111111", null, false, null, null);
        // O quarto entrou em "Aguardando Limpeza" e aparece no mapa assim.
        assertTrue(hotel.quarto(402).orElseThrow().isEmLimpeza());
        assertTrue(hotel.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 402)
                .findFirst().orElseThrow().get("emLimpeza").equals(true));
        assertFalse(hotel.listarLimpezasPendentes().isEmpty());
        // Nova reserva imediata (check-in hoje) é bloqueada.
        assertThrows(HotelService.QuartoOcupadoException.class,
                () -> criar(402, DIA, DIA.plusDays(2)));
        // Reserva futura do mesmo quarto continua valendo.
        Reserva futura = criar(402, DIA.plusDays(3), DIA.plusDays(5));
        hotel.cancelarReserva(futura.getId());
        // Só a Governança marca a limpeza como concluída.
        assertThrows(AcessoNegadoException.class,
                () -> hotel.concluirLimpeza(402, "Recepcionista", "recepcionista@imperialpalace.com"));
        Map<String, Object> feito = hotel.concluirLimpeza(402, "Governanta", "governanta@imperialpalace.com");
        assertEquals(false, feito.get("emLimpeza"));
        assertTrue(String.valueOf(feito.get("limpezaMarcadaPor")).contains("Governanta"),
                "registra quem marcou: " + feito.get("limpezaMarcadaPor"));
        assertFalse(hotel.quarto(402).orElseThrow().isEmLimpeza());
        assertTrue(hotel.listarLimpezasPendentes().isEmpty());
        // Depois da limpeza, o quarto aceita reserva imediata de novo.
        Reserva deNovo = criar(402, DIA, DIA.plusDays(2));
        hotel.cancelarReserva(deNovo.getId());
        // A Recepção foi avisada da conclusão.
        assertTrue(alertas.findAll().stream()
                .anyMatch(a -> "recepcao".equals(a.getPara())
                        && a.getMensagem().contains("Limpeza do quarto 402 concluída")));
    }

    @Test
    void checkoutDeRecepcaoTambemMarcaLimpeza() {
        Reserva r = pagar(criar(405, DIA, DIA.plusDays(2)));
        checkin(r.getId());
        hotel.checkout(r.getId());
        assertTrue(hotel.quarto(405).orElseThrow().isEmLimpeza());
        Map<String, Object> feito = hotel.concluirLimpeza(405, "Camareira", "camareira@imperialpalace.com");
        assertEquals(false, feito.get("emLimpeza"));
    }

    @Test
    void descontoManualNaDiaria() {
        // Gerente de Spa (liderança, mas não Gerente Geral): no máximo 15%.
        assertThrows(AcessoNegadoException.class,
                () -> hotel.aplicarDesconto("Gerente de Spa", 402, 20));
        Quarto com15 = hotel.aplicarDesconto("Gerente de Spa", 402, 15);
        assertEquals(15, com15.getDescontoPercentual());
        assertEquals(new BigDecimal("663.00"), com15.diariaEfetiva());
        // Gerente Geral: até 30%.
        Quarto com20 = hotel.aplicarDesconto("Gerente Geral", 402, 20);
        assertEquals(20, com20.getDescontoPercentual());
        assertEquals(new BigDecimal("624.00"), com20.diariaEfetiva());
        assertThrows(IllegalArgumentException.class,
                () -> hotel.aplicarDesconto("Gerente Geral", 402, 31));
        // Quem não é liderança não aplica desconto.
        assertThrows(AcessoNegadoException.class,
                () -> hotel.aplicarDesconto("Recepcionista", 402, 10));
        // A reserva usa a diária com desconto: qui 624 + sex 748,80 = 1.372,80 + 10% = 1.510,08.
        Reserva r = criar(402, DIA, DIA.plusDays(2));
        assertEquals(new BigDecimal("624.00"), r.getDiaria());
        assertEquals(new BigDecimal("1510.08"), r.totalAPagar());
        // O mapa mostra o preço com desconto.
        assertEquals(new BigDecimal("624.00"), hotel.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") == 402)
                .findFirst().orElseThrow().get("diaria"));
        hotel.cancelarReserva(r.getId());
        hotel.aplicarDesconto("Gerente Geral", 402, 0);
    }

    @Test
    void criarQuartoEMudarDiariaSoGerenteGeral() {
        Quarto novo = new Quarto(999, "Quarto Deluxe", "Teste", "x", "Jardim", 2, 32,
                new BigDecimal("500"), "");
        assertThrows(AcessoNegadoException.class,
                () -> hotel.criarQuarto("Gerente de Recepção", novo));
        Quarto criado = hotel.criarQuarto("Gerente Geral", novo);
        assertEquals(999, criado.getNumero());
        // Mudar a diária: Gerente de Recepção é 403; mudar só o nome passa.
        Quarto comDiariaNova = new Quarto(402, "Suíte Vista Piscina", "Suíte Vista Piscina", "x",
                "Piscina", 3, 45, new BigDecimal("600"), "");
        assertThrows(AcessoNegadoException.class,
                () -> hotel.atualizarQuarto("Gerente de Recepção", 402, comDiariaNova));
        Quarto soNome = new Quarto(402, "Suíte Vista Piscina", "Suíte Vista Piscina (nova)", "x",
                "Piscina", 3, 45, new BigDecimal("780"), "");
        assertEquals("Suíte Vista Piscina (nova)",
                hotel.atualizarQuarto("Gerente de Recepção", 402, soNome).getNome());
        assertEquals(new BigDecimal("600"),
                hotel.atualizarQuarto("Gerente Geral", 402, comDiariaNova).getDiaria());
    }
}
