package com.imperialpalace.web;

import com.imperialpalace.TestClockConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * §66 na API: POST /conta/plano ativa na hora (sem pendente) e o desconto
 * aparece igual na reserva criada e no extrato/folio.
 * Base: Deluxe R$ 500/noite, seg 16/11 → qua 18/11/2026 = R$ 1.000.
 * Relógio fixo: 12/11/2026 (quinta).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(TestClockConfig.Fixo.class)
class PlanosDescontoWebTest {

    private static final LocalDate CI = LocalDate.of(2026, 11, 16);
    private static final LocalDate CO = LocalDate.of(2026, 11, 18);

    @Autowired private MockMvc mock;

    private String token;

    @BeforeEach
    void criarHospede() throws Exception {
        String email = "planosweb." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        String corpo = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Planos Web\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        token = com.jayway.jsonpath.JsonPath.read(corpo, "$.token");
    }

    private void ativarPlano(String plano, String desconto) throws Exception {
        mock.perform(post("/api/conta/plano").header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plano\":\"" + plano + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plano").value(plano))
                .andExpect(jsonPath("$.planoPendente").value(""))
                .andExpect(jsonPath("$.desconto").value(desconto));
    }

    private String reservar(int quarto, String plano, double descontoPlano,
                            double subtotal, double taxa, double total) throws Exception {
        String corpo = mock.perform(post("/api/reservas").header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Planos Web\","
                                + "\"checkin\":\"" + CI + "\",\"checkout\":\"" + CO + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plano").value(plano))
                .andExpect(jsonPath("$.totalDiarias").value(1000.00))
                .andExpect(jsonPath("$.descontoPlano").value(descontoPlano))
                .andExpect(jsonPath("$.subtotalDiarias").value(subtotal))
                .andExpect(jsonPath("$.taxaServico").value(taxa))
                .andExpect(jsonPath("$.totalAPagar").value(total))
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(corpo, "$.id");
    }

    @Test
    void plusAtivaNaHoraEDescontoBateNaReservaENoExtrato() throws Exception {
        ativarPlano("PLUS", "0.20");
        // 1.000 − 200 (20%) = 800 + taxa 80 = 880.
        String id = reservar(207, "PLUS", 200.00, 800.00, 80.00, 880.00);
        mock.perform(get("/api/reservas/" + id + "/extrato").header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDiarias").value(1000.00))
                .andExpect(jsonPath("$.descontoPlano").value(200.00))
                .andExpect(jsonPath("$.taxaServico").value(80.00))
                .andExpect(jsonPath("$.totalAPagar").value(880.00));
    }

    @Test
    void essencialDa10ESemPlanoNaoDaDesconto() throws Exception {
        // Sem plano ativado: reserva sem desconto de plano.
        String corpo = mock.perform(post("/api/reservas").header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":208,\"hospedeNome\":\"Planos Web\","
                                + "\"checkin\":\"" + CI + "\",\"checkout\":\"" + CO
                                + "\",\"plano\":\"PREMIUM\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.descontoPlano").value(0))
                .andExpect(jsonPath("$.totalAPagar").value(1100.00))
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertFalse(corpo.contains("PREMIUM"), corpo);
        // Ativando o Essencial (grátis): 1.000 − 100 = 900 + taxa 90 = 990.
        ativarPlano("ESSENCIAL", "0.10");
        reservar(209, "ESSENCIAL", 100.00, 900.00, 90.00, 990.00);
        // Premium: 1.000 − 300 = 700 + taxa 70 = 770.
        ativarPlano("PREMIUM", "0.30");
        reservar(210, "PREMIUM", 300.00, 700.00, 70.00, 770.00);
    }
}
