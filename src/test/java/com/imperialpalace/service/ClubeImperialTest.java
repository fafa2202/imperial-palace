package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.ContaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Clube Imperial, testado de verdade:
 * - 1 ponto por R$ 1, creditado no check-in online sobre o valor pago;
 * - consumo como complemento no check-out, sem contar duas vezes;
 * - estorno se cancelar depois do check-in;
 * - pontos em dobro no mês do aniversário;
 * - plano + pontos combinados no desconto.
 *
 * Relógio fixo: 12/11/2026 (novembro — mês do aniversário nos testes de dobro).
 * Nota: os testes usam o 406 como "quarto livre" de R$ 500/noite porque o
 * 401 nasce ocupado no seed (como no snapshot da auditoria 2026-11-26) e o
 * 404 é Suíte Imperial (R$ 1.250) desde a correção dos tipos de quarto.
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class ClubeImperialTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    @Autowired
    private HotelService hotel;
    @Autowired
    private AuthService auth;
    @Autowired
    private ContaRepository contas;

    private Conta novaConta(String email, String nome) {
        auth.cadastroCliente(nome, email, "senha123");
        return contas.findById(email).orElseThrow();
    }

    private Reserva reservaPaga(String email, int quarto, LocalDate checkin, LocalDate checkout, String plano, long pontos) {
        Reserva reserva = hotel.criarReserva(quarto, "Hóspede Teste", checkin, checkout, email, plano, pontos);
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        return reserva;
    }

    private void checkin(String reservaId) {
        hotel.checkinOnline(reservaId, "Hóspede Teste", "52998224725", "CPF",
                null, null, null, List.of(), "14h", null, true);
    }

    @Test
    void pontosCreditadosNoCheckinOnlineSobreValorPago() {
        Conta conta = novaConta("clube1@email.com", "Clube Um");
        // 402 × 2 noites: 2 × 780 = 1.560 + taxa 156 = 1.716 pagos.
        Reserva reserva = reservaPaga(conta.getEmail(), 402, DIA, DIA.plusDays(2), null, 0);
        assertEquals(new BigDecimal("1716.00"), reserva.totalAPagar());

        HotelService.CheckinResult resultado = hotel.checkinOnline(reserva.getId(),
                "Hóspede Teste", "52998224725", "CPF", null, null, null, List.of(), "14h", null, true);

        assertEquals(1716, resultado.pontosGanhos(), "1 ponto por R$ 1 do valor pago");
        Conta atualizada = contas.findById(conta.getEmail()).orElseThrow();
        assertEquals(1716, atualizada.getPontos());
        assertEquals("Prata", com.imperialpalace.model.ClubeImperial.nivel(atualizada.getPontosVitalicios()),
                "1.716 pontos na vida = Prata");
        assertEquals(1716, reserva.getPontosCreditadosBase());
    }

    @Test
    void consumoComplementoNoCheckoutSemContarDuasVezes() {
        Conta conta = novaConta("clube2@email.com", "Clube Dois");
        // 406 × 1 noite: 500 + taxa 50 = 550 pagos → 550 pontos no check-in (Bronze ×1).
        Reserva reserva = reservaPaga(conta.getEmail(), 406, DIA, DIA.plusDays(1), null, 0);
        checkin(reserva.getId());
        assertEquals(550, contas.findById(conta.getEmail()).orElseThrow().getPontos());

        // Consumo de R$ 180 (spa) durante a estadia.
        hotel.pedirNoQuarto(reserva.getId(), "Spa — massagem 50 min", 1);

        HotelService.CheckoutResult checkout = hotel.checkoutDigital(reserva.getId(),
                "CARTAO", "4111111111111111", null, false, 5, "Ótimo!");
        // Complemento: só o consumo (R$ 180 × 1,0 Bronze) — a base não conta de novo.
        assertEquals(180, checkout.pontosComplemento());
        assertEquals(730, contas.findById(conta.getEmail()).orElseThrow().getPontos(),
                "550 da base + 180 do consumo = 730");
        assertEquals("REC-1-2026", checkout.recibo());
        assertEquals(new BigDecimal("180.00"), checkout.saldoPago(), "saldo era só o consumo");
    }

    @Test
    void estornoSeCancelarDepoisDoCheckin() {
        Conta conta = novaConta("clube3@email.com", "Clube Três");
        Reserva reserva = reservaPaga(conta.getEmail(), 406, DIA, DIA.plusDays(1), null, 0);
        checkin(reserva.getId());
        assertEquals(550, contas.findById(conta.getEmail()).orElseThrow().getPontos());

        hotel.cancelarReserva(reserva.getId());

        Conta atualizada = contas.findById(conta.getEmail()).orElseThrow();
        assertEquals(0, atualizada.getPontos(), "pontos do check-in voltam a 0 no cancelamento");
        assertEquals(0, atualizada.getPontosVitalicios());
    }

    @Test
    void pontosEmDobroNoMesDoAniversario() {
        // Conta com aniversário em novembro — mesmo mês do relógio fixo.
        auth.cadastroCliente("Aniversariante", "niver@email.com", "senha123",
                LocalDate.of(1990, 11, 20), null);
        Reserva reserva = reservaPaga("niver@email.com", 406, DIA, DIA.plusDays(1), null, 0);
        HotelService.CheckinResult resultado = hotel.checkinOnline(reserva.getId(),
                "Aniversariante", "52998224725", "CPF", LocalDate.of(1990, 11, 20),
                null, null, List.of(), "14h", null, true);
        assertEquals(1100, resultado.pontosGanhos(), "550 × 2 no mês do aniversário");
    }

    @Test
    void planoPremiumEPontosCombinados() {
        Conta conta = novaConta("clube4@email.com", "Clube Quatro");
        conta.setPontos(1000);
        conta.setPontosVitalicios(1000); // Prata (×1,25)
        contas.save(conta);

        // 402 × 2 noites Premium: 1.560 − 468 (30%) − 50 (1.000 pts) = 1.042 + taxa 104,20 = 1.146,20.
        Reserva reserva = hotel.criarReserva(402, "Hóspede Teste", DIA, DIA.plusDays(2),
                conta.getEmail(), "PREMIUM", 1000);
        assertEquals(new BigDecimal("468.00"), reserva.getDescontoPlano());
        assertEquals(new BigDecimal("50.00"), reserva.getDescontoPontos());
        assertEquals(new BigDecimal("1146.20"), reserva.totalAPagar());

        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        assertEquals(0, contas.findById(conta.getEmail()).orElseThrow().getPontos(),
                "os 1.000 pontos foram usados no pagamento");

        HotelService.CheckinResult resultado = hotel.checkinOnline(reserva.getId(),
                "Hóspede Teste", "52998224725", "CPF", null, null, null, List.of(), "14h", null, true);
        assertEquals(1433, resultado.pontosGanhos(), "1.146,20 × 1,25 (Prata) = 1.432,75 → 1.433");
        assertTrue(hotel.clubeDe(conta.getEmail()).get("nivel").equals("Prata"));
    }

    @Test
    void previaPontosMostraQuantoAEstadiaVaiDar() {
        Conta conta = novaConta("clube5@email.com", "Clube Cinco");
        Reserva reserva = hotel.criarReserva(402, "Hóspede Teste", DIA, DIA.plusDays(2),
                conta.getEmail(), null, 0);
        assertEquals(1716, hotel.previaPontos(reserva));
    }
}
