package com.imperialpalace.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Login individual pela API: credencial errada é recusada, acesso rápido
 * por cargo não existe mais (não há lista de contas), e o cadastro de
 * cliente cria a conta e entra com a visão de hóspede.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    @Autowired
    private MockMvc mock;

    @Test
    void loginComCredencialErradaERecusado() throws Exception {
        mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"camareira@imperialpalace.com\",\"senha\":\"errada\"}"))
                .andExpect(status().isUnauthorized());

        mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"nao-existe@imperialpalace.com\",\"senha\":\"imperial123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginComEmailIndividualFuncionaEDescobreOCargo() throws Exception {
        mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"gerente.geral@imperialpalace.com\",\"senha\":\"imperial123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cargo").value("Gerente Geral"))
                .andExpect(jsonPath("$.setor").value("Direção"))
                .andExpect(jsonPath("$.token").exists());
    }

    @Test
    void loginRapidoEntraSomenteNaContaDemoDeHospede() throws Exception {
        MvcResult resultado = mock.perform(post("/api/auth/login-hospede-demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario").value("hospede.demo@demo.imperialpalace.com"))
                .andExpect(jsonPath("$.cargo").value("Cliente"))
                .andExpect(jsonPath("$.ehLideranca").value(false))
                .andExpect(jsonPath("$.token").exists())
                .andReturn();
        String token = com.jayway.jsonpath.JsonPath.read(
                resultado.getResponse().getContentAsString(), "$.token");

        mock.perform(get("/api/meu-painel").header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("cliente"))
                .andExpect(jsonPath("$.indicadores").doesNotExist());

        // §69: cada clique volta para a MESMA conta demo persistente
        // (sair e voltar não perde a reserva feita na demo).
        String usuario1 = com.jayway.jsonpath.JsonPath.read(
                resultado.getResponse().getContentAsString(), "$.usuario");
        MvcResult segundo = mock.perform(post("/api/auth/login-hospede-demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cargo").value("Cliente"))
                .andReturn();
        String usuario2 = com.jayway.jsonpath.JsonPath.read(
                segundo.getResponse().getContentAsString(), "$.usuario");
        org.junit.jupiter.api.Assertions.assertEquals(usuario1, usuario2);
    }

    @Test
    void acessoRapidoPorCargoNaoExisteMais() throws Exception {
        // Não há endpoint que liste as contas/cargos para clicar e entrar.
        mock.perform(get("/api/auth/contas"))
                .andExpect(status().isNotFound());
    }

    @Test
    void meuPainelExigeLogin() throws Exception {
        mock.perform(get("/api/meu-painel"))
                .andExpect(status().isUnauthorized());

        mock.perform(get("/api/meu-painel").header("X-Auth-Token", "token-invalido"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cadastroDeClienteCriaContaEEntraComVisaoDeHospede() throws Exception {
        MvcResult resultado = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Teste Cliente\",\"email\":\"teste.cliente@email.com\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cargo").value("Cliente"))
                .andExpect(jsonPath("$.token").exists())
                .andReturn();
        String token = com.jayway.jsonpath.JsonPath.read(
                resultado.getResponse().getContentAsString(), "$.token");

        mock.perform(get("/api/meu-painel").header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("cliente"))
                .andExpect(jsonPath("$.reservas").doesNotExist())
                .andExpect(jsonPath("$.indicadores").doesNotExist());
    }

    @Test
    void cadastroDeClienteValidaSenhaEDuplicado() throws Exception {
        mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Curta\",\"email\":\"curta@email.com\",\"senha\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro", containsString("6 a 72 caracteres")));

        mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Duplo\",\"email\":\"duplo@email.com\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated());

        mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Duplo 2\",\"email\":\"duplo@email.com\",\"senha\":\"outra123\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void painelDaCamareiraViaApiNaoTemValoresFinanceiros() throws Exception {
        MvcResult resultado = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"camareira@imperialpalace.com\",\"senha\":\"imperial123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = com.jayway.jsonpath.JsonPath.read(
                resultado.getResponse().getContentAsString(), "$.token");

        mock.perform(get("/api/meu-painel").header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("governanca"))
                .andExpect(content -> {
                    String corpo = content.getResponse().getContentAsString();
                    if (corpo.contains("R$")) {
                        throw new AssertionError("painel da camareira não pode ter valores: " + corpo);
                    }
                });
    }
}
