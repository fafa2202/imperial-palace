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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Assistente de preferências em 6 etapas:
 * - salvar cada etapa persiste na conta (o JSON inteiro volta no
 *   GET /conta), pular uma etapa não apaga as outras, editar depois
 *   em "Preferências" grava a nova versão;
 * - sem token, 401;
 * - o painel da equipe devolve as preferências filtradas pelo cargo:
 *   alergias para todos (segurança), bebidas/comidas para o Concierge,
 *   quarto/rotina para a Governança, lazer para o Spa — e nada do que
 *   não é do cargo (ex.: o Spa não vê bebidas, a Governança não vê
 *   bebidas); hóspede recebe 403 e sem token 401.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PreferenciasWizardTest {

    @Autowired
    private MockMvc mock;

    private static final String SENHA_DEMO = "imperial123";
    private static final String CARTAO_TESTE = "4111111111111111";

    private static final String PREFS_COMPLETAS = "{"
            + "\"preferencias\":[\"massagens\",\"frigobar\"],\"alergias\":\"sem glúten\","
            + "\"bebidas\":[\"cafe\",\"suco\"],\"semAlcool\":false,\"bebidasObs\":\"café forte, sem açúcar\","
            + "\"cafeManha\":[\"frutas\",\"ovos\"],\"dieta\":[\"vegetariano\"],\"comidasObs\":\"feijoada\","
            + "\"travesseiro\":\"firme\",\"temperatura\":\"agradavel\",\"andar\":\"alto\","
            + "\"silencioso\":true,\"cama\":\"king\",\"toalhasExtras\":true,\"blackout\":false,"
            + "\"acordar\":\"07:00\",\"limpezaHora\":\"10:00\",\"naoPerturbe\":true,"
            + "\"earlyCheckin\":false,\"lateCheckout\":true,"
            + "\"lazer\":[\"spa\",\"piscina\"]}";

    private String hospedeToken;

    @BeforeEach
    void criarHospede() throws Exception {
        String email = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Hospede Teste\",\"email\":\"" + email + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        hospedeToken = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private String login(String usuario) throws Exception {
        MvcResult r = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\"" + SENHA_DEMO + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private void salvarPrefs(String token, String json) throws Exception {
        // preferenciasJson é uma STRING (o JSON das preferências dentro
        // de outra string) — tem que ir escapada no corpo.
        String body = new com.fasterxml.jackson.databind.ObjectMapper()
                .writeValueAsString(java.util.Map.of("preferenciasJson", json));
        mock.perform(post("/api/conta/preferencias")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content(body))
                .andExpect(status().isOk());
    }

    private String lerPrefs() throws Exception {
        MvcResult r = mock.perform(get("/api/conta")
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andReturn();
        // A resposta sai em UTF-8; sem o charset explícito o MockMvc
        // decodifica como Latin-1 e os acentos viram mojibake.
        return com.jayway.jsonpath.JsonPath.read(
                r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.preferenciasJson");
    }

    private String criarReservaPaga(String token, int quarto) throws Exception {
        LocalDate ci = LocalDate.now();
        LocalDate co = LocalDate.now().plusDays(2);
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Teste Hospede\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String id = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
        mock.perform(post("/api/reservas/" + id + "/pagamento-cartao")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAGA"));
        return id;
    }

    @Test
    void salvarSeisEtapasPersisteNaConta() throws Exception {
        salvarPrefs(hospedeToken, PREFS_COMPLETAS);
        String salvo = lerPrefs();
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"bebidas\":[\"cafe\",\"suco\"]"), salvo);
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"travesseiro\":\"firme\""), salvo);
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"acordar\":\"07:00\""), salvo);
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"lazer\":[\"spa\",\"piscina\"]"), salvo);
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"alergias\":\"sem glúten\""), salvo);
    }

    @Test
    void pularEtapaNaoApagaAsOutras() throws Exception {
        salvarPrefs(hospedeToken, "{\"preferencias\":[\"massagens\"],\"alergias\":\"sem amendoim\"}");
        org.junit.jupiter.api.Assertions.assertTrue(lerPrefs().contains("sem amendoim"));
        // Avança para a etapa 3 sem responder a 2: o cliente manda o JSON
        // com as etapas respondidas até aqui — a 1 continua lá.
        salvarPrefs(hospedeToken,
                "{\"preferencias\":[\"massagens\"],\"alergias\":\"sem amendoim\","
                        + "\"cafeManha\":[\"frutas\"],\"dieta\":[],\"comidasObs\":\"\"}");
        String salvo = lerPrefs();
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("sem amendoim"), salvo);
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"cafeManha\":[\"frutas\"]"), salvo);
    }

    @Test
    void editarDepoisEmPreferenciasGravaNovaVersao() throws Exception {
        salvarPrefs(hospedeToken, PREFS_COMPLETAS);
        salvarPrefs(hospedeToken, PREFS_COMPLETAS.replace("[\"cafe\",\"suco\"]", "[\"cha\",\"agua\"]"));
        String salvo = lerPrefs();
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"bebidas\":[\"cha\",\"agua\"]"), salvo);
        org.junit.jupiter.api.Assertions.assertTrue(salvo.contains("\"travesseiro\":\"firme\""), salvo);
    }

    @Test
    void salvarPreferenciasSemToken401() throws Exception {
        String body = new com.fasterxml.jackson.databind.ObjectMapper()
                .writeValueAsString(java.util.Map.of("preferenciasJson", PREFS_COMPLETAS));
        mock.perform(post("/api/conta/preferencias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void equipeVePreferenciasFiltradasPorCargo() throws Exception {
        salvarPrefs(hospedeToken, PREFS_COMPLETAS);
        String reservaId = criarReservaPaga(hospedeToken, 404);

        // Concierge: bebidas/comidas + alergias; quarto/rotina/lazer não.
        String concierge = login("concierge@imperialpalace.com");
        java.util.Map<String, Object> prefsConcierge = prefsDaReserva(concierge, 404);
        org.junit.jupiter.api.Assertions.assertEquals("sem glúten", prefsConcierge.get("alergias"));
        org.junit.jupiter.api.Assertions.assertTrue(((java.util.List<?>) prefsConcierge.get("bebidas")).contains("cafe"));
        org.junit.jupiter.api.Assertions.assertEquals("café forte, sem açúcar", prefsConcierge.get("bebidasObs"));
        org.junit.jupiter.api.Assertions.assertTrue(((java.util.List<?>) prefsConcierge.get("cafeManha")).contains("frutas"));
        org.junit.jupiter.api.Assertions.assertFalse(prefsConcierge.containsKey("travesseiro"));
        org.junit.jupiter.api.Assertions.assertFalse(prefsConcierge.containsKey("acordar"));
        // O Concierge organiza o lazer (passeios, transfer): vê a seção.
        org.junit.jupiter.api.Assertions.assertTrue(((java.util.List<?>) prefsConcierge.get("lazer")).contains("spa"));

        // Governança: quarto/rotina + alergias; bebidas/comidas não.
        // (Não existe "governanca@" — o login da Governança é a Governanta.)
        String governanca = login("governanta@imperialpalace.com");
        java.util.Map<String, Object> prefsGovernanca = prefsDaReserva(governanca, 404);
        org.junit.jupiter.api.Assertions.assertEquals("sem glúten", prefsGovernanca.get("alergias"));
        org.junit.jupiter.api.Assertions.assertEquals("firme", prefsGovernanca.get("travesseiro"));
        org.junit.jupiter.api.Assertions.assertEquals("07:00", prefsGovernanca.get("acordar"));
        org.junit.jupiter.api.Assertions.assertFalse(prefsGovernanca.containsKey("bebidas"));
        org.junit.jupiter.api.Assertions.assertFalse(prefsGovernanca.containsKey("cafeManha"));

        // Spa: lazer + alergias; bebidas e quarto não.
        String spa = login("gerente.spa@imperialpalace.com");
        java.util.Map<String, Object> prefsSpa = prefsDaReserva(spa, 404);
        org.junit.jupiter.api.Assertions.assertEquals("sem glúten", prefsSpa.get("alergias"));
        org.junit.jupiter.api.Assertions.assertTrue(((java.util.List<?>) prefsSpa.get("lazer")).contains("spa"));
        org.junit.jupiter.api.Assertions.assertFalse(prefsSpa.containsKey("bebidas"));
        org.junit.jupiter.api.Assertions.assertFalse(prefsSpa.containsKey("travesseiro"));

        // Hóspede não entra no painel; sem token, 401.
        mock.perform(get("/api/equipe/painel").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/equipe/painel"))
                .andExpect(status().isUnauthorized());

        // Limpeza: cancela a reserva de teste.
        mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk());
    }

    /** Preferências da reserva do quarto dado, no painel da equipe (token dado). */
    @SuppressWarnings("unchecked")
    private java.util.Map<String, Object> prefsDaReserva(String token, int quarto) throws Exception {
        MvcResult r = mock.perform(get("/api/equipe/painel").header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andReturn();
        java.util.List<java.util.Map<String, Object>> reservas =
                com.jayway.jsonpath.JsonPath.read(
                        r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                        "$.reservas");
        java.util.Map<String, Object> linha = reservas.stream()
                .filter(m -> Integer.valueOf(quarto).equals(m.get("quarto")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("reserva do quarto " + quarto + " não apareceu no painel"));
        Object prefs = linha.get("preferencias");
        org.junit.jupiter.api.Assertions.assertNotNull(prefs, "preferencias ausentes na linha do painel");
        return (java.util.Map<String, Object>) prefs;
    }
}
