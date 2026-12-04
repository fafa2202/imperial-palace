package com.imperialpalace.web;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.ReservaRepository;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Webhook do Asaas (POST /api/asaas/webhook), com o token vindo da
 * configuração (asaas.webhook-token=test-token neste teste):
 * - sem token no header ou com token errado → 401, sem confirmar nada;
 * - token certo + PAYMENT_RECEIVED (ou PAYMENT_CONFIRMED) + id conhecido
 *   → reserva AGUARDANDO_PIX vira PAGA (a confirmação que o site usa
 *   quando tiver URL pública; por enquanto a principal é o polling);
 * - id desconhecido ou evento diferente → 200, sem efeito.
 */
@SpringBootTest(properties = {"asaas.webhook-token=test-token"})
@AutoConfigureMockMvc
class AsaasWebhookTest {

    @Autowired
    private MockMvc mock;

    @Autowired
    private ReservaRepository reservasRepo;

    private String hospedeToken;
    private String reservaId;

    /** Um quarto diferente por teste: o banco de testes (H2 em memória) é
     *  compartilhado entre as classes de teste, e a reserva fica
     *  AGUARDANDO_PIX — sem quarto único, o próximo teste pegava 409. */
    private static final AtomicInteger PROXIMO_QUARTO = new AtomicInteger(301);

    @BeforeEach
    void criarReservaAguardandoPix() throws Exception {
        String email = "webhook." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Hospede Webhook\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        hospedeToken = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
        // Datas distantes (+90/+92 dias), para não colidir com os outros testes.
        LocalDate ci = LocalDate.now().plusDays(90);
        LocalDate co = LocalDate.now().plusDays(92);
        int quarto = PROXIMO_QUARTO.getAndIncrement();
        MvcResult rr = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Hospede Webhook\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        reservaId = com.jayway.jsonpath.JsonPath.read(rr.getResponse().getContentAsString(), "$.id");
        mock.perform(post("/api/reservas/" + reservaId + "/pagamento-pix")
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_PIX"));
        // A cobrança real (Asaas) seria criada no gerarPix; aqui o id
        // externo é simulado para o webhook encontrar a reserva.
        Reserva reserva = reservasRepo.findById(reservaId).orElseThrow();
        reserva.setPagamentoExternoId("pay_teste");
        reservasRepo.save(reserva);
    }

    @AfterEach
    void limparReserva() {
        if (reservaId != null) {
            reservasRepo.deleteById(reservaId);
            reservaId = null;
        }
    }

    private String corpoWebhook(String evento, String pagamentoId) {
        return "{\"event\":\"" + evento + "\",\"payment\":{\"id\":\"" + pagamentoId + "\"}}";
    }

    @Test
    void tokenErradoOuAusenteRejeitado() throws Exception {
        mock.perform(post("/api/asaas/webhook")
                        .header("asaas-access-token", "token-errado")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpoWebhook("PAYMENT_RECEIVED", "pay_teste")))
                .andExpect(status().isUnauthorized());
        mock.perform(post("/api/asaas/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpoWebhook("PAYMENT_RECEIVED", "pay_teste")))
                .andExpect(status().isUnauthorized());
        mock.perform(get("/api/reservas/" + reservaId)
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_PIX"));
    }

    @Test
    void tokenCertoConfirmaReserva() throws Exception {
        mock.perform(post("/api/asaas/webhook")
                        .header("asaas-access-token", "test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpoWebhook("PAYMENT_RECEIVED", "pay_teste")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
        mock.perform(get("/api/reservas/" + reservaId)
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAGA"))
                .andExpect(jsonPath("$.chaveDigital").isNotEmpty());
    }

    @Test
    void pagamentoConfirmadoTambemConfirma() throws Exception {
        mock.perform(post("/api/asaas/webhook")
                        .header("asaas-access-token", "test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpoWebhook("PAYMENT_CONFIRMED", "pay_teste")))
                .andExpect(status().isOk());
        mock.perform(get("/api/reservas/" + reservaId)
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAGA"));
    }

    @Test
    void idDesconhecidoOuEventoDiferenteSemEfeito() throws Exception {
        mock.perform(post("/api/asaas/webhook")
                        .header("asaas-access-token", "test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpoWebhook("PAYMENT_RECEIVED", "pay_inexistente")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
        mock.perform(post("/api/asaas/webhook")
                        .header("asaas-access-token", "test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpoWebhook("PAYMENT_CREATED", "pay_teste")))
                .andExpect(status().isOk());
        mock.perform(get("/api/reservas/" + reservaId)
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_PIX"));
    }
}
