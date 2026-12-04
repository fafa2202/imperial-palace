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
 * Reserva e pagamento exigem login (regressão: visitante conseguia
 * reservar e pagar sem conta). Sem token é 401; reserva de outra conta
 * é 403; a recepção continua podendo fazer check-in/check-out.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReservaAuthTest {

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

    private String criarOutroHospede() throws Exception {
        String email = "outro." + UUID.randomUUID().toString().substring(0, 8) + "@email.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Outro Hospede\",\"email\":\"" + email + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private String criarReserva(String token, int quarto) throws Exception {
        LocalDate ci = LocalDate.now().plusDays(30);
        LocalDate co = LocalDate.now().plusDays(32);
        return criarReserva(token, quarto, ci, co);
    }

    /** Reserva com datas explícitas (o check-in só abre no dia da chegada). */
    private String criarReserva(String token, int quarto, LocalDate ci, LocalDate co) throws Exception {
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Teste Hospede\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contaEmail").value(hospedeEmail))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    }

    private void pagar(String token, String reservaId) throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAGA"));
    }

    private void cancelar(String token, String reservaId) throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                        .header("X-Auth-Token", token))
                .andExpect(status().isOk());
    }

    @Test
    void reservaSemLoginDevolve401() throws Exception {
        LocalDate ci = LocalDate.now().plusDays(30);
        LocalDate co = LocalDate.now().plusDays(32);
        String corpo = "{\"quartoNumero\":401,\"hospedeNome\":\"Visitante\","
                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}";

        mock.perform(post("/api/reservas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo))
                .andExpect(status().isUnauthorized());

        mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", "token-invalido")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void pagamentoSemLogin401EDonoDiferente403() throws Exception {
        String tokenDono = hospedeToken;
        String tokenOutro = criarOutroHospede();
        String reservaId = criarReserva(tokenDono, 402);
        try {
            // Visitante não paga: 401 sem token e com token inválido.
            mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                    .andExpect(status().isUnauthorized());
            mock.perform(post("/api/reservas/" + reservaId + "/pagamento-pix")
                            .header("X-Auth-Token", "token-invalido"))
                    .andExpect(status().isUnauthorized());

            // Outro hóspede não paga a reserva alheia: 403.
            mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                            .header("X-Auth-Token", tokenOutro)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                    .andExpect(status().isForbidden());

            // O dono paga normalmente.
            pagar(tokenDono, reservaId);
        } finally {
            cancelar(tokenDono, reservaId);
        }
    }

    @Test
    void consultaECancelarExigemDonoOuEquipe() throws Exception {
        String tokenDono = hospedeToken;
        String tokenOutro = criarOutroHospede();
        String reservaId = criarReserva(tokenDono, 403);
        try {
            mock.perform(get("/api/reservas/" + reservaId))
                    .andExpect(status().isUnauthorized());
            mock.perform(get("/api/reservas/" + reservaId)
                            .header("X-Auth-Token", tokenOutro))
                    .andExpect(status().isForbidden());
            mock.perform(get("/api/reservas/" + reservaId)
                            .header("X-Auth-Token", tokenDono))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(reservaId));

            mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                            .header("X-Auth-Token", tokenOutro))
                    .andExpect(status().isForbidden());
        } finally {
            cancelar(tokenDono, reservaId);
        }
    }

    @Test
    void checkinOnlineExigeDono() throws Exception {
        String tokenDono = hospedeToken;
        String tokenOutro = criarOutroHospede();
        String tokenRecepcao = login("recepcionista@imperialpalace.com");
        // O check-in só abre no dia da chegada: a reserva é de hoje.
        String reservaId = criarReserva(tokenDono, 404, LocalDate.now(), LocalDate.now().plusDays(2));
        try {
            pagar(tokenDono, reservaId);
            String corpo = "{\"nomeCompleto\":\"Teste Hospede\",\"documento\":\"11144477735\","
                    + "\"documentoTipo\":\"CPF\",\"dataNascimento\":\"1990-05-10\",\"telefone\":\"(11) 90000-0000\","
                    + "\"endereco\":\"Rua Teste, 1\",\"acompanhantes\":[],\"horaChegadaPrevista\":\"14:00\","
                    + "\"pedidosEspeciais\":\"\",\"aceitouTermos\":true}";

            mock.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(corpo))
                    .andExpect(status().isUnauthorized());
            mock.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                            .header("X-Auth-Token", tokenOutro)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(corpo))
                    .andExpect(status().isForbidden());

            mock.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                            .header("X-Auth-Token", tokenDono)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(corpo))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.checkinFeito").value(true));
        } finally {
            // Depois do check-in, o hóspede não cancela mais sozinho
            // (autoatendimento): a limpeza é feita pela Recepção.
            cancelar(tokenRecepcao, reservaId);
        }
    }

    @Test
    void checkinDeRecepcaoExigeEquipe() throws Exception {
        String tokenDono = hospedeToken;
        String tokenRecepcao = login("recepcionista@imperialpalace.com");
        // O check-in só abre no dia da chegada: a reserva é de hoje.
        String reservaId = criarReserva(tokenDono, 405, LocalDate.now(), LocalDate.now().plusDays(2));
        try {
            pagar(tokenDono, reservaId);

            mock.perform(post("/api/reservas/" + reservaId + "/checkin"))
                    .andExpect(status().isUnauthorized());
            mock.perform(post("/api/reservas/" + reservaId + "/checkin")
                            .header("X-Auth-Token", tokenDono))
                    .andExpect(status().isForbidden());

            mock.perform(post("/api/reservas/" + reservaId + "/checkin")
                            .header("X-Auth-Token", tokenRecepcao))
                    .andExpect(status().isOk());
        } finally {
            cancelar(tokenDono, reservaId);
        }
    }

    @Test
    void checkoutDigitalExigeDono() throws Exception {
        String tokenDono = hospedeToken;
        String tokenOutro = criarOutroHospede();
        String reservaId = criarReserva(tokenDono, 406);
        try {
            pagar(tokenDono, reservaId);

            mock.perform(post("/api/reservas/" + reservaId + "/checkout-digital")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"meioPagamento\":\"CARTAO\",\"numeroCartao\":\"" + CARTAO_TESTE + "\"}"))
                    .andExpect(status().isUnauthorized());
            mock.perform(post("/api/reservas/" + reservaId + "/checkout-digital")
                            .header("X-Auth-Token", tokenOutro)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"meioPagamento\":\"CARTAO\",\"numeroCartao\":\"" + CARTAO_TESTE + "\"}"))
                    .andExpect(status().isForbidden());
        } finally {
            cancelar(tokenDono, reservaId);
        }
    }
}
