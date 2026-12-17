package com.imperialpalace.web;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rodada de QA de 17/12/2026 (dia da apresentação):
 * - liderança sem financeiro (Governanta, Gerente de Spa...) consegue
 *   salvar o painel da gestão (estoque/escala) sem apagar nem ver os
 *   números financeiros — antes o salvamento era recusado com 403;
 * - método HTTP errado é 405 e Content-Type errado é 415 (nunca 500);
 * - data inválida em parâmetro responde mensagem amigável, sem detalhe
 *   interno do Spring em inglês;
 * - cadastro de menor de 18 anos é recusado no backend, como na tela;
 * - cartão vencido não fica salvo.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GestaoPersistenciaEErrosApiTest {

    @Autowired
    private MockMvc mock;

    private static final String SENHA_DEMO = "imperial123";

    private String login(String usuario) throws Exception {
        MvcResult r = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\""
                                + SENHA_DEMO + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                r.getResponse().getContentAsString(), "$.token");
    }

    @Test
    void governantaSalvaPainelSemVerNemApagarFinanceiro() throws Exception {
        String token = login("governanta@imperialpalace.com");
        // GET vem sem os números financeiros (e sem diária média/RevPAR).
        MvcResult get = mock.perform(get("/api/admin/painel")
                        .header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receita").doesNotExist())
                .andExpect(jsonPath("$.financeiroMensal").doesNotExist())
                .andExpect(jsonPath("$.indicadores.RevPAR").doesNotExist())
                .andReturn();
        String doc = get.getResponse().getContentAsString();
        // Salvar o mesmo documento + estado da gestão (estoque) funciona:
        // as chaves financeiras ausentes são preservadas no servidor.
        String comEstoque = doc.substring(0, doc.length() - 1)
                + ",\"estoqueGestao\":{\"qa\":1}}";
        mock.perform(put("/api/admin/painel")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conteudoJson\":"
                                + new com.fasterxml.jackson.databind.ObjectMapper()
                                        .writeValueAsString(comEstoque) + "}"))
                .andExpect(status().isOk());
        // O estado salvo volta no GET, ainda sem financeiro.
        mock.perform(get("/api/admin/painel").header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estoqueGestao.qa").value(1))
                .andExpect(jsonPath("$.receita").doesNotExist());
        // Tentar gravar número financeiro diferente continua proibido.
        String adulterado = doc.substring(0, doc.length() - 1)
                + ",\"receita\":999999}";
        mock.perform(put("/api/admin/painel")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conteudoJson\":"
                                + new com.fasterxml.jackson.databind.ObjectMapper()
                                        .writeValueAsString(adulterado) + "}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void metodoErradoE405ETipoErradoE415() throws Exception {
        mock.perform(get("/api/admin/quartos"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.erro").exists());
        mock.perform(delete("/api/quartos"))
                .andExpect(status().isMethodNotAllowed());
        mock.perform(post("/api/auth/login")
                        .contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.erro").exists());
    }

    @Test
    void dataInvalidaRespondeAmigavelSemDetalheInterno() throws Exception {
        mock.perform(get("/api/reservas/disponibilidade")
                        .param("quarto", "103")
                        .param("checkin", "abc")
                        .param("checkout", LocalDate.now().plusDays(2).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("Failed to convert"))))
                .andExpect(jsonPath("$.erro",
                        containsString("confira os dados")));
    }

    @Test
    void cadastroDeMenorDeIdadeRecusado() throws Exception {
        String email = "menor." + UUID.randomUUID().toString().substring(0, 8)
                + "@exemplo.com";
        String nascimentoMenor = LocalDate.now().minusYears(10).toString();
        mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Menor Teste\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\",\"dataNascimento\":\""
                                + nascimentoMenor + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro", containsString("18 anos")));
    }

    @Test
    void cartaoVencidoNaoFicaSalvo() throws Exception {
        String email = "cartao." + UUID.randomUUID().toString().substring(0, 8)
                + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Cartao Teste\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated()).andReturn();
        String token = com.jayway.jsonpath.JsonPath.read(
                r.getResponse().getContentAsString(), "$.token");
        mock.perform(post("/api/cartoes")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"5555555555554444\","
                                + "\"nomeTitular\":\"Cartao Teste\",\"validade\":\"01/20\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro", containsString("vencido")));
    }
}
