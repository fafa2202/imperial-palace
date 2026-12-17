package com.imperialpalace.web;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Auditoria de qualidade (backend HTTP): webhook MP fail-closed, consulta mascarada,
 * papéis só com login de equipe, RBAC por cargo, notificações com login,
 * DTO de cartão sem token, corpo nulo 400, headers de segurança,
 * documento inválido não deixa trava, login sem vazar senha.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SegurancaWebTest {

    @Autowired
    private MockMvc mock;

    private String email;
    private String token;

    @BeforeEach
    void criarHospede() throws Exception {
        email = "segweb." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Seg Web\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated()).andReturn();
        token = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private String loginEquipe(String usuario) throws Exception {
        MvcResult r = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\"imperial123\"}"))
                .andExpect(status().isOk()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private String criarReservaPaga(int quarto) throws Exception {
        LocalDate ci = LocalDate.now().plusDays(60);
        LocalDate co = ci.plusDays(2);
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Seg Web\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        String id = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
        mock.perform(post("/api/reservas/" + id + "/pagamento-cartao")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"4111111111111111\",\"parcelas\":1}"))
                .andExpect(status().isOk());
        return id;
    }

    @Test
    void webhookMercadoPagoSemSegredoRecusa() throws Exception {
        String id = criarReservaPaga(301);
        mock.perform(post("/api/webhooks/mercadopago")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"external_reference\":\"" + id + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void consultaPublicaMascaradaSemChaveDocumentoPix() throws Exception {
        String id = criarReservaPaga(302);
        String corpo = mock.perform(get("/api/reservas/consultar")
                        .param("codigo", id).param("email", email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chaveDigital").value(""))
                .andExpect(jsonPath("$.pixCopiaCola").value(""))
                .andExpect(jsonPath("$.contaEmail").value(""))
                .andReturn().getResponse().getContentAsString();
        assertFalse(corpo.contains(email), "consulta não expõe o e-mail: " + corpo);
    }

    @Test
    void papeisDaEquipeExigemLoginDeEquipe() throws Exception {
        mock.perform(get("/api/equipe/papeis")).andExpect(status().isUnauthorized());
        mock.perform(get("/api/equipe/papeis").header("X-Auth-Token", token))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/equipe/papeis")
                        .header("X-Auth-Token", loginEquipe("recepcionista@imperialpalace.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(34));
    }

    @Test
    void camareiraNaoCancelaNemVeChegadas() throws Exception {
        String id = criarReservaPaga(303);
        String camareira = loginEquipe("camareira@imperialpalace.com");
        mock.perform(post("/api/reservas/" + id + "/cancelar").header("X-Auth-Token", camareira))
                .andExpect(status().isForbidden());
        mock.perform(post("/api/reservas/" + id + "/checkout").header("X-Auth-Token", camareira))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/equipe/chegadas-hoje").header("X-Auth-Token", camareira))
                .andExpect(status().isForbidden());
        // Visão limitada da reserva para equipe fora da recepção.
        String corpo = mock.perform(get("/api/reservas/" + id).header("X-Auth-Token", camareira))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chaveDigital").value(""))
                .andReturn().getResponse().getContentAsString();
        assertFalse(corpo.contains(email));
    }

    @Test
    void notificacoesExigemLogin() throws Exception {
        mock.perform(get("/api/notificacoes")).andExpect(status().isUnauthorized());
        mock.perform(post("/api/notificacoes/lidas")).andExpect(status().isUnauthorized());
        mock.perform(get("/api/notificacoes").header("X-Auth-Token", token))
                .andExpect(status().isOk());
    }

    @Test
    void cartaoSalvoSemTokenNoDto() throws Exception {
        String corpo = mock.perform(post("/api/cartoes")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"4111111111111111\",\"nomeTitular\":\"Seg Web\",\"validade\":\"12/30\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bandeira").value("Visa"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(corpo.contains("tokenAsaas"), corpo);
        assertFalse(corpo.contains(email), corpo);
        String lista = mock.perform(get("/api/cartoes").header("X-Auth-Token", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(lista.contains("tokenAsaas"), lista);
    }

    @Test
    void corpoNuloDa400Nao500() throws Exception {
        mock.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        mock.perform(post("/api/reservas").header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        mock.perform(post("/api/conta/plano").header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginErradoNaoVazaSenhaDaEquipe() throws Exception {
        String corpo = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"camareira@imperialpalace.com\",\"senha\":\"errada\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertFalse(corpo.contains("imperial123"), corpo);
    }

    @Test
    void documentoInvalidoNaoDeixaTrava() throws Exception {
        LocalDate ci = LocalDate.now().plusDays(70);
        LocalDate co = ci.plusDays(2);
        mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":304,\"hospedeNome\":\"Seg Web\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\","
                                + "\"documento\":\"123\",\"documentoTipo\":\"CPF\"}"))
                .andExpect(status().isBadRequest());
        // O quarto continua livre: a criação seguinte funciona.
        mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":304,\"hospedeNome\":\"Seg Web\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void headersDeSegurancaECacheDeAssets() throws Exception {
        mock.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("Referrer-Policy"));
    }

    @Test
    void planoPremiumAtivaNaHoraNaApi() throws Exception {
        // §66: assinar ativa na hora — plano ativo, sem pendente, 30%.
        mock.perform(post("/api/conta/plano")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plano\":\"PREMIUM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plano").value("PREMIUM"))
                .andExpect(jsonPath("$.planoPendente").value(""))
                .andExpect(jsonPath("$.desconto").value("0.30"));
    }

    @Test
    void quartosPublicoSemCamposInternos() throws Exception {
        String corpo = mock.perform(get("/api/quartos"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(corpo.contains("manutencaoMotivo"), corpo);
        assertFalse(corpo.contains("limpezaMarcadaPor"), corpo);
        assertTrue(corpo.contains("\"numero\""));
    }
}
