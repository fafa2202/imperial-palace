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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * §65 — acessos da gestão nova: cada cargo vê só a sua parte.
 * Proprietário tem as 30 seções; piscineiro só a parte dele; governança
 * sem valores e sem lista de hóspedes; RH/Compras sem caixa nem reservas;
 * abrir reserva/extrato/chegadas bloqueado (403) fora de quem atende.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AcessosGestaoTest {

    @Autowired
    private MockMvc mock;

    private static final String SENHA_DEMO = "imperial123";
    private String hospedeToken;
    private String reservaId;

    @BeforeEach
    void criarReservaPaga() throws Exception {
        String email = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Hospede Teste\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated()).andReturn();
        hospedeToken = com.jayway.jsonpath.JsonPath.read(
                r.getResponse().getContentAsString(), "$.token");
        LocalDate ci = LocalDate.now();
        LocalDate co = LocalDate.now().plusDays(2);
        MvcResult rr = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":402,\"hospedeNome\":\"Teste Hospede\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        reservaId = com.jayway.jsonpath.JsonPath.read(
                rr.getResponse().getContentAsString(), "$.id");
        mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"4111111111111111\",\"parcelas\":1}"))
                .andExpect(status().isOk());
    }

    private String login(String usuario) throws Exception {
        MvcResult r = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\""
                                + SENHA_DEMO + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                r.getResponse().getContentAsString(), "$.token");
    }

    private void cancelar() throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                .header("X-Auth-Token", hospedeToken)).andExpect(status().isOk());
    }

    @Test
    void proprietarioVeTudoPiscineiroSoAPArteDele() throws Exception {
        try {
            mock.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"usuario\":\"proprietario@imperialpalace.com\",\"senha\":\""
                                    + SENHA_DEMO + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.secoesGestao.length()").value(30))
                    .andExpect(jsonPath("$.secoesGestao", hasItem("proprietario")))
                    .andExpect(jsonPath("$.secoesGestao", hasItem("financeiro")))
                    .andExpect(jsonPath("$.podeVerValores").value(true));
            mock.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"usuario\":\"piscineiro@imperialpalace.com\",\"senha\":\""
                                    + SENHA_DEMO + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.secoesGestao", hasItem("manutencao")))
                    .andExpect(jsonPath("$.secoesGestao", not(hasItem("financeiro"))))
                    .andExpect(jsonPath("$.secoesGestao", not(hasItem("proprietario"))))
                    .andExpect(jsonPath("$.secoesGestao", not(hasItem("hospedes"))))
                    .andExpect(jsonPath("$.secoesGestao", not(hasItem("resumo"))))
                    .andExpect(jsonPath("$.podeVerValores").value(false));
        } finally {
            cancelar();
        }
    }

    @Test
    void piscineiroGovernancaRhSemReservasNemValores() throws Exception {
        try {
            for (String usuario : new String[] {
                    "piscineiro@imperialpalace.com", "camareira@imperialpalace.com",
                    "governanta@imperialpalace.com", "rh@imperialpalace.com",
                    "analista.compras@imperialpalace.com", "vigilante@imperialpalace.com" }) {
                String token = login(usuario);
                boolean governanca = usuario.startsWith("governanta")
                        || usuario.startsWith("camareira");
                // Governança vê a estadia vigente (prepara o quarto), sem total;
                // os demais não recebem a reserva.
                mock.perform(get("/api/equipe/painel").header("X-Auth-Token", token))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.reservas[?(@.reservaId=='" + reservaId + "')].total")
                                .doesNotExist());
                if (!governanca) {
                    mock.perform(get("/api/equipe/painel").header("X-Auth-Token", token))
                            .andExpect(jsonPath("$.reservas[?(@.reservaId=='" + reservaId + "')]")
                                    .doesNotExist());
                }
                mock.perform(get("/api/reservas/" + reservaId).header("X-Auth-Token",
                                usuario.startsWith("governanta") || usuario.startsWith("camareira")
                                        ? token : token))
                        .andExpect(usuario.startsWith("governanta")
                                || usuario.startsWith("camareira")
                                ? status().isOk() : status().isForbidden());
                mock.perform(get("/api/equipe/chegadas-hoje").header("X-Auth-Token", token))
                        .andExpect(status().isForbidden());
                mock.perform(get("/api/hospede/" + reservaId + "/extrato")
                                .header("X-Auth-Token", token))
                        .andExpect(status().isForbidden());
            }
            // Governança abre a reserva da limpeza, mas sem nenhum valor.
            String governanta = login("governanta@imperialpalace.com");
            mock.perform(get("/api/reservas/" + reservaId).header("X-Auth-Token", governanta))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalGeral").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.diaria").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.chaveDigital").value(""));
            // Recepção e proprietário veem com valores.
            String recepcao = login("recepcionista@imperialpalace.com");
            mock.perform(get("/api/equipe/painel").header("X-Auth-Token", recepcao))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reservas[?(@.reservaId=='" + reservaId + "')].total")
                            .exists());
            mock.perform(get("/api/equipe/chegadas-hoje").header("X-Auth-Token", recepcao))
                    .andExpect(status().isOk());
        } finally {
            cancelar();
        }
    }

    @Test
    void rhEComprasSemCaixaNoMeuPainel() throws Exception {
        try {
            for (String usuario : new String[] {
                    "rh@imperialpalace.com", "analista.compras@imperialpalace.com" }) {
                String token = login(usuario);
                mock.perform(get("/api/meu-painel").header("X-Auth-Token", token))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.caixa").doesNotExist())
                        .andExpect(jsonPath("$.indicadores").doesNotExist())
                        .andExpect(jsonPath("$.secoesGestao", not(hasItem("financeiro"))));
            }
            String financeiro = login("financeiro@imperialpalace.com");
            mock.perform(get("/api/meu-painel").header("X-Auth-Token", financeiro))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.caixa").exists())
                    .andExpect(jsonPath("$.secoesGestao", hasItem("financeiro")));
            // Spa só recebe reserva com spa (esta não tem): lista sem ela.
            String spa = login("massoterapeuta@imperialpalace.com");
            mock.perform(get("/api/equipe/painel").header("X-Auth-Token", spa))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reservas[?(@.reservaId=='" + reservaId + "')]")
                            .doesNotExist());
        } finally {
            cancelar();
        }
    }
}
