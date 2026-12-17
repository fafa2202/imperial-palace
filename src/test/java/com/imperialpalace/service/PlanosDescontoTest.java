package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Reserva;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * §66 (17/12/2026): desconto dos planos aplica de verdade na reserva —
 * Essencial 10%, Plus 20%, Premium 30%. Assinar/trocar ativa na hora
 * (pagamento da mensalidade segue demonstrativo); sem plano não há
 * desconto e pedir plano no corpo da reserva não dá desconto nenhum.
 *
 * Base dos valores: Deluxe R$ 500/noite, seg 16/11 → qua 18/11/2026
 * (2 noites sem tarifa de fim de semana) = R$ 1.000 de diárias.
 * Taxa de serviço de 10% sobre as diárias já com desconto.
 * Relógio fixo: 12/11/2026 (quinta).
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class PlanosDescontoTest {

    private static final LocalDate CI = LocalDate.of(2026, 11, 16); // segunda
    private static final LocalDate CO = LocalDate.of(2026, 11, 18); // quarta

    @Autowired private HotelService hotel;
    @Autowired private AuthService auth;

    private String email;

    @BeforeEach
    void criarHospede() {
        email = "planos." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Hóspede Planos", email, "senha123");
    }

    private Reserva reservar(int quarto) {
        return hotel.criarReserva(quarto, "Hóspede Planos", CI, CO,
                email, null, 0, 2, false, false, false);
    }

    private static void conferir(Reserva r, String plano, String desconto,
                                 String subtotal, String taxa, String total) {
        assertEquals(plano, r.getPlano());
        assertEquals(new BigDecimal("1000.00"), r.totalDiarias(), "2 × R$ 500");
        assertEquals(new BigDecimal(desconto), r.getDescontoPlano(), "desconto do plano");
        assertEquals(new BigDecimal(subtotal), r.subtotalDiarias(), "diárias com desconto");
        assertEquals(new BigDecimal(taxa), r.taxaServico(), "taxa de 10% sobre o subtotal");
        assertEquals(new BigDecimal(total), r.totalAPagar(), "total a pagar");
    }

    @Test
    void essencialAtivoDa10PorCento() {
        Conta c = hotel.trocarPlano(email, "ESSENCIAL");
        assertEquals("ESSENCIAL", c.getPlano());
        assertNull(c.getPlanoPendente());
        // 1.000 − 100 (10%) = 900 + taxa 90 = 990.
        conferir(reservar(207), "ESSENCIAL", "100.00", "900.00", "90.00", "990.00");
    }

    @Test
    void plusAssinadoAtivaNaHoraEDa20PorCento() {
        Conta c = hotel.trocarPlano(email, "PLUS");
        assertEquals("PLUS", c.getPlano(), "Plus ativa na hora, sem ficar pendente");
        assertNull(c.getPlanoPendente());
        assertNull(c.getPlanoPendenteDesde());
        // 1.000 − 200 (20%) = 800 + taxa 80 = 880.
        conferir(reservar(208), "PLUS", "200.00", "800.00", "80.00", "880.00");
    }

    @Test
    void premiumAssinadoAtivaNaHoraEDa30PorCentoEDowngradeVoltaAoEssencial() {
        Conta c = hotel.trocarPlano(email, "PREMIUM");
        assertEquals("PREMIUM", c.getPlano());
        assertNull(c.getPlanoPendente());
        // 1.000 − 300 (30%) = 700 + taxa 70 = 770.
        conferir(reservar(209), "PREMIUM", "300.00", "700.00", "70.00", "770.00");
        // Downgrade/cancelar volta ao Essencial e a reserva seguinte usa 10%.
        Conta c2 = hotel.trocarPlano(email, null);
        assertEquals("ESSENCIAL", c2.getPlano());
        conferir(reservar(210), "ESSENCIAL", "100.00", "900.00", "90.00", "990.00");
    }

    @Test
    void semPlanoNaoTemDescontoNemPedindoPremiumNoCorpo() {
        // Conta nova, sem ativar plano: pedir PREMIUM no corpo não dá nada.
        Reserva r = hotel.criarReserva(211, "Hóspede Planos", CI, CO,
                email, "PREMIUM", 0, 2, false, false, false);
        assertNull(r.getPlano());
        assertEquals(0, r.getDescontoPlano().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("1100.00"), r.totalAPagar(), "1.000 + taxa 100, sem desconto");
    }

    @Test
    void quemEstaNoEssencialNaoGanhaDescontoDePlanoPago() {
        hotel.trocarPlano(email, "ESSENCIAL");
        // Mesmo pedindo PREMIUM no corpo, vale só o plano atual: 10%.
        Reserva r = hotel.criarReserva(601, "Hóspede Planos", CI, CO,
                email, "PREMIUM", 0, 2, false, false, false);
        conferir(r, "ESSENCIAL", "100.00", "900.00", "90.00", "990.00");
    }

    @Test
    void cupomAplicaDepoisDoPlanoSemDuplicar() {
        hotel.trocarPlano(email, "PLUS");
        // Prévia/validação do cupom já desconta o plano da base:
        // base = 1.000 − 200 (Plus) = 800; BEMVINDO10 = 10% de 800 = 80.
        HotelService.ValidacaoCupom v =
                hotel.validarCupomParaReserva("BEMVINDO10", 602, CI, CO, "PLUS");
        assertEquals(new BigDecimal("80.00"), v.desconto());
        Reserva r = hotel.criarReserva(602, "Hóspede Planos", CI, CO,
                email, null, 0, 2, false, false, false, "BEMVINDO10");
        assertEquals(new BigDecimal("200.00"), r.getDescontoPlano());
        assertEquals(new BigDecimal("80.00"), r.getDescontoCupom(),
                "cupom sobre o que sobrou do plano, sem duplicar");
        // 1.000 − 200 − 80 = 720 + taxa 72 = 792.
        assertEquals(new BigDecimal("720.00"), r.subtotalDiarias());
        assertEquals(new BigDecimal("792.00"), r.totalAPagar());
    }

    @Test
    void planoInvalidoEhErroENaoMudaOPlanoAtual() {
        hotel.trocarPlano(email, "PLUS");
        assertThrows(IllegalArgumentException.class, () -> hotel.trocarPlano(email, "OURO"));
        conferir(reservar(603), "PLUS", "200.00", "800.00", "80.00", "880.00");
    }
}
