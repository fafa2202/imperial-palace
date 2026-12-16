package com.imperialpalace.web;

import com.imperialpalace.TestClockConfig;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Quarta revisão de qualidade, camada web: consumo no fólio, realocação,
 * precificação por noite e cupons — RBAC incluído.
 * Relógio fixo em 12/11/2026 (quinta-feira): 402 = 780/936/936 por noite.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(TestClockConfig.Fixo.class)
class FolioRealocacaoPrecificacaoWebTest {

    @Autowired
    private MockMvc mvc;

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    private String login(String usuario) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\"imperial123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return body.split("\"token\":\"")[1].split("\"")[0];
    }

    private String criarHospede() throws Exception {
        String email = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        String body = mvc.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Hospede Teste\",\"email\":\"" + email
                                + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return body.split("\"token\":\"")[1].split("\"")[0];
    }

    private String criarReservaPaga(String token, int quarto, LocalDate ci, LocalDate co) throws Exception {
        return criarReservaPaga(token, quarto, ci, co, null);
    }

    private String criarReservaPaga(String token, int quarto, LocalDate ci, LocalDate co, String cupom) throws Exception {
        String cupomJson = cupom == null ? "" : ",\"cupomCodigo\":\"" + cupom + "\"";
        String reserva = mvc.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Hospede Teste\",\"checkin\":\"" + ci
                                + "\",\"checkout\":\"" + co + "\",\"hospedes\":2" + cupomJson + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = reserva.split("\"id\":\"")[1].split("\"")[0];
        mvc.perform(post("/api/reservas/" + id + "/pagamento-cartao")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"4111111111111111\",\"parcelas\":1}"))
                .andExpect(status().isOk());
        return id;
    }

    private void checkinOnline(String token, String reservaId) throws Exception {
        mvc.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nomeCompleto\":\"Hospede Teste\",\"documento\":\"52998224725\","
                                + "\"documentoTipo\":\"CPF\",\"acompanhantes\":[],"
                                + "\"horaChegadaPrevista\":\"14h\",\"aceitouTermos\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void consumoSoEquipeEHospedada() throws Exception {
        String hospede = criarHospede();
        String recepcao = login("recepcionista@imperialpalace.com");
        String governanta = login("governanta@imperialpalace.com");
        String spa = login("massoterapeuta@imperialpalace.com");
        String reservaId = criarReservaPaga(hospede, 402, DIA, DIA.plusDays(2));
        String consumo = "{\"descricao\":\"Massagem relaxante\",\"valor\":180,\"setor\":\"Spa\"}";
        // O hóspede não lança consumo na própria conta.
        mvc.perform(post("/api/hospede/" + reservaId + "/consumo")
                        .header("X-Auth-Token", hospede)
                        .contentType(MediaType.APPLICATION_JSON).content(consumo))
                .andExpect(status().isForbidden());
        // A Governança não lança consumo.
        mvc.perform(post("/api/hospede/" + reservaId + "/consumo")
                        .header("X-Auth-Token", governanta)
                        .contentType(MediaType.APPLICATION_JSON).content(consumo))
                .andExpect(status().isForbidden());
        // Só PAGA, sem check-in: rejeitado.
        mvc.perform(post("/api/hospede/" + reservaId + "/consumo")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON).content(consumo))
                .andExpect(status().isConflict());
        checkinOnline(hospede, reservaId);
        mvc.perform(post("/api/hospede/" + reservaId + "/consumo")
                        .header("X-Auth-Token", spa)
                        .contentType(MediaType.APPLICATION_JSON).content(consumo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalConsumos").value(180.0))
                .andExpect(jsonPath("$.consumos[0].setor").value("Spa"))
                .andExpect(jsonPath("$.consumos[0].descricao").value("Massagem relaxante"));
    }

    @Test
    void checkoutComSaldoBloqueia409EConcluiAposQuitar() throws Exception {
        String hospede = criarHospede();
        String recepcao = login("recepcionista@imperialpalace.com");
        String spa = login("massoterapeuta@imperialpalace.com");
        String reservaId = criarReservaPaga(hospede, 402, DIA, DIA.plusDays(2));
        checkinOnline(hospede, reservaId);
        mvc.perform(post("/api/hospede/" + reservaId + "/consumo")
                        .header("X-Auth-Token", spa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"descricao\":\"Massagem relaxante\",\"valor\":180,\"setor\":\"Spa\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/reservas/" + reservaId + "/checkout")
                        .header("X-Auth-Token", recepcao))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro", containsString("180,00")));
        mvc.perform(post("/api/reservas/" + reservaId + "/quitar-saldo")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meioPagamento\":\"PIX\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldoRestante").value(0.0));
        mvc.perform(post("/api/reservas/" + reservaId + "/checkout")
                        .header("X-Auth-Token", recepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONCLUIDA"));
    }

    @Test
    void realocarUpgradeEIsencao403() throws Exception {
        String hospede = criarHospede();
        String recepcao = login("recepcionista@imperialpalace.com");
        String gg = login("gerente.geral@imperialpalace.com");
        String reservaId = criarReservaPaga(hospede, 406, DIA.plusDays(5), DIA.plusDays(7));
        // O hóspede não realoca.
        mvc.perform(post("/api/reservas/" + reservaId + "/realocar")
                        .header("X-Auth-Token", hospede)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"novoQuarto\":402}"))
                .andExpect(status().isForbidden());
        // Upgrade 406 → 402 (ter+qua): +560 de diárias, +616 na conta (com taxa).
        mvc.perform(post("/api/reservas/" + reservaId + "/realocar")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"novoQuarto\":402}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quartoNumero").value(402))
                .andExpect(jsonPath("$.diferencaPendente").value(616.0));
        // Isenção: a Recepção não pode (403); o Gerente Geral pode.
        String reserva2 = criarReservaPaga(hospede, 406, DIA.plusDays(8), DIA.plusDays(10));
        mvc.perform(post("/api/reservas/" + reserva2 + "/realocar")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"novoQuarto\":405,\"isentarDiferenca\":true,\"motivo\":\"Manutenção\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/reservas/" + reserva2 + "/realocar")
                        .header("X-Auth-Token", gg)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"novoQuarto\":405,\"isentarDiferenca\":true,\"motivo\":\"Manutenção\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quartoNumero").value(405))
                .andExpect(jsonPath("$.diferencaPendente").value(0));
    }

    @Test
    void realocacaoOpcoesSoLivresELimpos() throws Exception {
        String hospede = criarHospede();
        String recepcao = login("recepcionista@imperialpalace.com");
        String reservaId = criarReservaPaga(hospede, 406, DIA.plusDays(5), DIA.plusDays(7));
        mvc.perform(get("/api/reservas/" + reservaId + "/realocacao-opcoes")
                        .header("X-Auth-Token", hospede))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/reservas/" + reservaId + "/realocacao-opcoes")
                        .header("X-Auth-Token", recepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].numero", hasItem(402)))
                .andExpect(jsonPath("$[*].numero", hasItem(405)))
                .andExpect(jsonPath("$[?(@.numero == 406)]", hasSize(0)));
    }

    @Test
    void precoNoitesPublicoECupomValidar() throws Exception {
        // Preço por noite é público: 402 qui→dom = 780, 936, 936.
        mvc.perform(get("/api/reservas/preco-noites")
                        .param("quarto", "402")
                        .param("checkin", "2026-11-12")
                        .param("checkout", "2026-11-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].valor").value(780.0))
                .andExpect(jsonPath("$[1].valor").value(936.0))
                .andExpect(jsonPath("$[2].valor").value(936.0));
        // BEMVINDO10: 10% de 1.716 = 171,60.
        mvc.perform(get("/api/cupons/validar")
                        .param("codigo", "BEMVINDO10")
                        .param("quarto", "402")
                        .param("checkin", "2026-11-12")
                        .param("checkout", "2026-11-14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valido").value(true))
                .andExpect(jsonPath("$.desconto").value(171.6));
        // Cupom inexistente e expirado: inválido, sem alterar o valor.
        mvc.perform(get("/api/cupons/validar")
                        .param("codigo", "NAOEXISTE")
                        .param("quarto", "402")
                        .param("checkin", "2026-11-12")
                        .param("checkout", "2026-11-14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valido").value(false))
                .andExpect(jsonPath("$.desconto").value(0.0));
        // Reserva criada com o cupom já traz o desconto.
        String hospede = criarHospede();
        String reservaId = criarReservaPaga(hospede, 402, DIA, DIA.plusDays(2), "BEMVINDO10");
        mvc.perform(get("/api/reservas/" + reservaId + "/extrato")
                        .header("X-Auth-Token", hospede))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.descontoCupom").value(171.6))
                .andExpect(jsonPath("$.totalAPagar").value(1698.84));
        // Reserva com cupom inexistente: 400.
        mvc.perform(post("/api/reservas")
                        .header("X-Auth-Token", hospede)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quarto\":402,\"hospedeNome\":\"Hospede Teste\",\"checkin\":\"2026-11-17\","
                                + "\"checkout\":\"2026-11-19\",\"hospedes\":2,\"cupomCodigo\":\"NAOEXISTE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void precificacaoECuponsSoGerenteGeral() throws Exception {
        String recepcao = login("recepcionista@imperialpalace.com");
        String gg = login("gerente.geral@imperialpalace.com");
        mvc.perform(get("/api/admin/precificacao")
                        .header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/precificacao")
                        .header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fimSemanaAtivo").value(true))
                .andExpect(jsonPath("$.multiplicadorFimSemana").value(1.2));
        mvc.perform(put("/api/admin/precificacao")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fimSemanaAtivo\":true,\"multiplicadorFimSemana\":1.5,\"temporadas\":[]}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/precificacao")
                        .header("X-Auth-Token", gg)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fimSemanaAtivo\":true,\"multiplicadorFimSemana\":1.5,\"temporadas\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.multiplicadorFimSemana").value(1.5));
        mvc.perform(get("/api/admin/cupons")
                        .header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/cupons")
                        .header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].codigo", hasItem("BEMVINDO10")));
        mvc.perform(post("/api/admin/cupons")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"TESTE20\",\"tipo\":\"PERCENTUAL\",\"valor\":20,"
                                + "\"validadeInicio\":\"2026-11-12\",\"validadeFim\":\"2026-12-12\","
                                + "\"valorMinimo\":0,\"ativo\":true}"))
                .andExpect(status().isForbidden());
        String criado = mvc.perform(post("/api/admin/cupons")
                        .header("X-Auth-Token", gg)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"TESTE20\",\"tipo\":\"PERCENTUAL\",\"valor\":20,"
                                + "\"validadeInicio\":\"2026-11-12\",\"validadeFim\":\"2026-12-12\","
                                + "\"valorMinimo\":0,\"ativo\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo").value("TESTE20"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(criado.split("\"id\":")[1].split("[,}]")[0]);
        mvc.perform(put("/api/admin/cupons/" + id)
                        .header("X-Auth-Token", gg)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"TESTE20\",\"tipo\":\"PERCENTUAL\",\"valor\":25,"
                                + "\"validadeInicio\":\"2026-11-12\",\"validadeFim\":\"2026-12-12\","
                                + "\"valorMinimo\":0,\"ativo\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valor").value(25.0));
        mvc.perform(delete("/api/admin/cupons/" + id)
                        .header("X-Auth-Token", gg))
                .andExpect(status().isOk());
    }
}
