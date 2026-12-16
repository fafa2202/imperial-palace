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
 * História 3a/3b/3c no HTTP: consulta pública por código + e-mail (sem
 * login), alteração de datas logada e cancelamento de reserva paga —
 * com o bloqueio de autoatendimento depois do check-in.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ConsultaReservaTest {

    @Autowired
    private MockMvc mock;

    // Sem conta demo de hóspede: cada teste cria a sua própria conta.
    private String hospedeEmail;
    private String hospedeToken;
    private static final String SENHA_DEMO = "imperial123";
    private static final String CARTAO_TESTE = "4111111111111111";

    @BeforeEach
    void criarHospede() throws Exception {
        hospedeEmail = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Hospede Teste\",\"email\":\"" + hospedeEmail + "\",\"senha\":\"senha123\"}"))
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

    private String criarReserva(String token, int quarto, LocalDate ci, LocalDate co) throws Exception {
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Teste Hospede\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    }

    private void pagar(String token, String reservaId) throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                .andExpect(status().isOk());
    }

    private void checkinOnline(String token, String reservaId) throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nomeCompleto\":\"Teste Hospede\",\"documento\":\"11144477735\","
                                + "\"documentoTipo\":\"CPF\",\"dataNascimento\":null,\"telefone\":\"\","
                                + "\"endereco\":\"\",\"acompanhantes\":[],\"horaChegadaPrevista\":\"14:00\","
                                + "\"pedidosEspeciais\":\"\",\"aceitouTermos\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void consultar_codigoEEmailCertos_mostraReserva_semLogin() throws Exception {
        String token = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(45);
        LocalDate co = LocalDate.now().plusDays(47);
        String id = criarReserva(token, 406, ci, co);
        mock.perform(get("/api/reservas/consultar")
                        .param("codigo", id)
                        .param("email", hospedeEmail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.quartoNumero").value(406))
                .andExpect(jsonPath("$.status").value("TRAVADA"));
    }

    @Test
    void consultar_emailErrado_ouCodigoErrado_mesmo404() throws Exception {
        String token = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(45);
        LocalDate co = LocalDate.now().plusDays(47);
        String id = criarReserva(token, 407, ci, co);
        String erroEmail = mock.perform(get("/api/reservas/consultar")
                        .param("codigo", id)
                        .param("email", "outro@email.com"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String erroCodigo = mock.perform(get("/api/reservas/consultar")
                        .param("codigo", "xxxxxx")
                        .param("email", hospedeEmail))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertEquals(erroEmail, erroCodigo,
                "código errado e e-mail errado devolvem o mesmo 404, sem revelar qual falhou");
    }

    @Test
    void consultar_cancelarSemLogin_401_eComDonoLogado_funciona() throws Exception {
        String token = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(45);
        LocalDate co = LocalDate.now().plusDays(47);
        String id = criarReserva(token, 408, ci, co);
        // Sem login não cancela mais (código+e-mail não bastam).
        mock.perform(post("/api/reservas/consultar/cancelar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"" + id + "\",\"email\":\"" + hospedeEmail + "\"}"))
                .andExpect(status().isUnauthorized());
        mock.perform(post("/api/reservas/consultar/cancelar")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"" + id + "\",\"email\":\"" + hospedeEmail + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"));
    }

    @Test
    void consultar_cancelarComEmailErrado_404() throws Exception {
        String token = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(45);
        LocalDate co = LocalDate.now().plusDays(47);
        String id = criarReserva(token, 301, ci, co);
        mock.perform(post("/api/reservas/consultar/cancelar")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"" + id + "\",\"email\":\"outro@email.com\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void alterarDatas_logado_mudaDatasERecalculaTotal() throws Exception {
        String token = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(45);
        LocalDate co = LocalDate.now().plusDays(47);
        String id = criarReserva(token, 302, ci, co);
        pagar(token, id);
        LocalDate novaCo = co.plusDays(1);
        mock.perform(post("/api/reservas/" + id + "/alterar-datas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkin\":\"" + ci + "\",\"checkout\":\"" + novaCo + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conflito").value(false))
                // Total esperado com a precificação por noite (sex/sáb × 1,2)
                // + taxa de 10%; a diferença é o novo total menos o pago.
                .andExpect(jsonPath("$.novoTotal").value(totalEsperado(780, ci, novaCo)))
                .andExpect(jsonPath("$.diferenca").value(
                        Math.round((totalEsperado(780, ci, novaCo) - totalEsperado(780, ci, co)) * 100.0) / 100.0))
                .andExpect(jsonPath("$.reserva.checkout").value(novaCo.toString()))
                .andExpect(jsonPath("$.reserva.diferencaPendente").value(
                        Math.round((totalEsperado(780, ci, novaCo) - totalEsperado(780, ci, co)) * 100.0) / 100.0));
    }

    /** Total esperado de uma estadia (regra do servidor: sex/sáb × 1,2,
     *  + taxa de 10% sobre as diárias) — espelha a precificação para o
     *  teste não depender do dia da semana em que roda. */
    private static double totalEsperado(double diaria, LocalDate ci, LocalDate co) {
        double total = 0;
        for (LocalDate d = ci; d.isBefore(co); d = d.plusDays(1)) {
            boolean fimDeSemana = d.getDayOfWeek() == java.time.DayOfWeek.FRIDAY
                    || d.getDayOfWeek() == java.time.DayOfWeek.SATURDAY;
            total += diaria * (fimDeSemana ? 1.2 : 1.0);
        }
        return Math.round(total * 1.1 * 100.0) / 100.0;
    }

    @Test
    void cancelarPaga_logado_antesDoCheckin_funciona() throws Exception {
        String token = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(45);
        LocalDate co = LocalDate.now().plusDays(47);
        String id = criarReserva(token, 303, ci, co);
        pagar(token, id);
        mock.perform(post("/api/reservas/" + id + "/cancelar")
                        .header("X-Auth-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"));
        // O quarto fica livre na hora: outra reserva nas mesmas datas passa.
        criarReserva(token, 303, ci, co);
    }

    @Test
    void cancelarPaga_logado_aposCheckin_bloqueiaParaHospedeELiberaParaRecepcao() throws Exception {
        String token = hospedeToken;
        // O check-in só abre no dia da chegada: a reserva é de hoje.
        LocalDate ci = LocalDate.now();
        LocalDate co = LocalDate.now().plusDays(2);
        String id = criarReserva(token, 304, ci, co);
        pagar(token, id);
        checkinOnline(token, id);
        mock.perform(post("/api/reservas/" + id + "/cancelar")
                        .header("X-Auth-Token", token))
                .andExpect(status().isConflict());
        String tokenRecepcao = login("recepcionista@imperialpalace.com");
        mock.perform(post("/api/reservas/" + id + "/cancelar")
                        .header("X-Auth-Token", tokenRecepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"));
    }
}
