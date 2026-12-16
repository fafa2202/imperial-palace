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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RBAC do painel da equipe e do financeiro (segunda revisão de qualidade):
 * - /equipe/painel e /equipe/alertas exigem token de equipe (401 sem ele,
 *   403 para hóspede) e o perfil vem DO CARGO de quem chamou — o parâmetro
 *   "perfil" da URL é ignorado, então um usuário do Spa não consegue pedir
 *   a fila da Recepção (com totais);
 * - /admin/painel devolve os números financeiros só para Proprietário,
 *   Gerente Geral e Gerente Financeiro — Gerente de Spa recebe o documento
 *   sem receita, lucro e relatórios;
 * - criar quarto e mudar diária: só o Gerente Geral (403 para os outros);
 * - desconto manual: Gerente Geral 0–30%, demais lideranças no máximo 15%;
 * - "Limpeza concluída": só a Governança;
 * - o comprovante: a reserva paga devolve todos os campos que o QR
 *   codifica (código, quarto, hóspede, datas, total, pago, chave).
 */
@SpringBootTest
@AutoConfigureMockMvc
class RbacEquipeTest {

    @Autowired
    private MockMvc mock;

    private static final String SENHA_DEMO = "imperial123";
    private static final String CARTAO_TESTE = "4111111111111111";

    // Sem conta demo de hóspede: cada teste cria a sua própria conta.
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

    private void cancelarComo(String token, String reservaId) throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                        .header("X-Auth-Token", token))
                .andExpect(status().isOk());
    }

    @Test
    void equipePainelExigeTokenDeEquipe() throws Exception {
        mock.perform(get("/api/equipe/painel")).andExpect(status().isUnauthorized());
        mock.perform(get("/api/equipe/alertas")).andExpect(status().isUnauthorized());
        String hospede = hospedeToken;
        mock.perform(get("/api/equipe/painel").header("X-Auth-Token", hospede))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/equipe/alertas").header("X-Auth-Token", hospede))
                .andExpect(status().isForbidden());
    }

    @Test
    void equipePainelIgnoraPerfilDaUrl() throws Exception {
        String hospede = hospedeToken;
        String reservaId = criarReservaPaga(hospede, 402);
        try {
            // Spa pedindo a fila da Recepção: recebe SÓ o seu perfil, sem totais.
            String spa = login("gerente.spa@imperialpalace.com");
            mock.perform(get("/api/equipe/painel?perfil=recepcao").header("X-Auth-Token", spa))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.perfil").value("spa"))
                    .andExpect(jsonPath("$.reservas[?(@.reservaId=='" + reservaId + "')].total").doesNotExist());
            // Recepção vê a mesma reserva COM o total.
            String recepcao = login("recepcionista@imperialpalace.com");
            mock.perform(get("/api/equipe/painel").header("X-Auth-Token", recepcao))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.perfil").value("recepcao"))
                    .andExpect(jsonPath("$.reservas[?(@.reservaId=='" + reservaId + "')].total").exists());
        } finally {
            cancelarComo(hospede, reservaId);
        }
    }

    @Test
    void adminPainelFinanceiroSoParaTresCargos() throws Exception {
        String spa = login("gerente.spa@imperialpalace.com");
        mock.perform(get("/api/admin/painel").header("X-Auth-Token", spa))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receita").doesNotExist())
                .andExpect(jsonPath("$.lucro").doesNotExist())
                .andExpect(jsonPath("$.despesas").doesNotExist())
                .andExpect(jsonPath("$.financeiroMensal").doesNotExist())
                .andExpect(jsonPath("$.indicadores.Receita").doesNotExist());
        String gerenteGeral = login("gerente.geral@imperialpalace.com");
        mock.perform(get("/api/admin/painel").header("X-Auth-Token", gerenteGeral))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receita").value(326400))
                .andExpect(jsonPath("$.lucro").value(88300));
        String hospede = hospedeToken;
        mock.perform(get("/api/admin/painel").header("X-Auth-Token", hospede))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/admin/usuarios").header("X-Auth-Token", hospede))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/admin/usuarios")).andExpect(status().isUnauthorized());
    }

    @Test
    void criarQuartoEMudarDiariaSoGerenteGeral() throws Exception {
        String recepcao = login("gerente.recepcao@imperialpalace.com");
        String gerenteGeral = login("gerente.geral@imperialpalace.com");
        String quartoNovo = "{\"numero\":999,\"tipo\":\"Quarto Deluxe\",\"nome\":\"Teste\",\"descricao\":\"x\","
                + "\"vista\":\"Jardim\",\"capacidade\":2,\"metragemM2\":32,\"diaria\":500,\"foto\":\"\"}";
        mock.perform(post("/api/admin/quartos").header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON).content(quartoNovo))
                .andExpect(status().isForbidden());
        try {
            mock.perform(post("/api/admin/quartos").header("X-Auth-Token", gerenteGeral)
                            .contentType(MediaType.APPLICATION_JSON).content(quartoNovo))
                    .andExpect(status().isCreated());
            // Mudar a diária: Gerente de Recepção é 403; Gerente Geral passa.
            String diariaNova = "{\"numero\":402,\"tipo\":\"Suíte Vista Piscina\",\"nome\":\"Suíte Vista Piscina\","
                    + "\"descricao\":\"x\",\"vista\":\"Piscina\",\"capacidade\":3,\"metragemM2\":45,\"diaria\":600,\"foto\":\"\"}";
            mock.perform(put("/api/admin/quartos/402").header("X-Auth-Token", recepcao)
                            .contentType(MediaType.APPLICATION_JSON).content(diariaNova))
                    .andExpect(status().isForbidden());
            mock.perform(put("/api/admin/quartos/402").header("X-Auth-Token", gerenteGeral)
                            .contentType(MediaType.APPLICATION_JSON).content(diariaNova))
                    .andExpect(status().isOk());
            // O mapa mostra a diária nova na hora.
            mock.perform(get("/api/quartos/mapa"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.numero==402)].diaria", hasItem(600.0)));
        } finally {
            // Restaura a diária do 402 e apaga o quarto de teste.
            String diariaOriginal = "{\"numero\":402,\"tipo\":\"Suíte Vista Piscina\",\"nome\":\"Suíte Vista Piscina\","
                    + "\"descricao\":\"x\",\"vista\":\"Piscina\",\"capacidade\":3,\"metragemM2\":45,\"diaria\":780,\"foto\":\"\"}";
            mock.perform(put("/api/admin/quartos/402").header("X-Auth-Token", gerenteGeral)
                    .contentType(MediaType.APPLICATION_JSON).content(diariaOriginal));
            mock.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/admin/quartos/999")
                    .header("X-Auth-Token", gerenteGeral));
        }
    }

    @Test
    void atualizarQuartoParcialNaoApagaCampos() throws Exception {
        // Regressão: mandar só a diária não pode apagar tipo, nome,
        // descrição, vista, capacidade, metragem e foto do quarto (o 402
        // ao vivo ficou com tipo null e capacidade 0 por causa disso).
        String gerenteGeral = login("gerente.geral@imperialpalace.com");
        try {
            mock.perform(put("/api/admin/quartos/405").header("X-Auth-Token", gerenteGeral)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"diaria\":800}"))
                    .andExpect(status().isOk());
            mock.perform(get("/api/quartos/mapa"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.numero==405)].diaria", hasItem(800.0)))
                    .andExpect(jsonPath("$[?(@.numero==405)].tipo", hasItem("Suíte Vista Piscina")))
                    .andExpect(jsonPath("$[?(@.numero==405)].capacidade", hasItem(3)))
                    .andExpect(jsonPath("$[?(@.numero==405)].metragemM2", hasItem(45)));
        } finally {
            mock.perform(put("/api/admin/quartos/405").header("X-Auth-Token", gerenteGeral)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"diaria\":780}"));
        }
    }

    @Test
    void descontoManualComTetoPorCargo() throws Exception {
        String spa = login("gerente.spa@imperialpalace.com");
        String gerenteGeral = login("gerente.geral@imperialpalace.com");
        try {
            mock.perform(post("/api/admin/quartos/402/desconto").header("X-Auth-Token", spa)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"descontoPercentual\":20}"))
                    .andExpect(status().isForbidden());
            mock.perform(post("/api/admin/quartos/402/desconto").header("X-Auth-Token", spa)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"descontoPercentual\":15}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.descontoPercentual").value(15))
                    .andExpect(jsonPath("$.diariaEfetiva").value(663.0));
            mock.perform(post("/api/admin/quartos/402/desconto").header("X-Auth-Token", gerenteGeral)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"descontoPercentual\":20}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.diariaEfetiva").value(624.0));
            mock.perform(post("/api/admin/quartos/402/desconto").header("X-Auth-Token", gerenteGeral)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"descontoPercentual\":31}"))
                    .andExpect(status().isBadRequest());
            // O mapa mostra o preço com desconto na hora.
            mock.perform(get("/api/quartos/mapa"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.numero==402)].diaria", hasItem(624.0)))
                    .andExpect(jsonPath("$[?(@.numero==402)].descontoPercentual", hasItem(20)));
        } finally {
            mock.perform(post("/api/admin/quartos/402/desconto").header("X-Auth-Token", gerenteGeral)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"descontoPercentual\":0}"));
        }
    }

    @Test
    void limpezaConcluirSoGovernanca() throws Exception {
        String hospede = hospedeToken;
        String reservaId = criarReservaPaga(hospede, 405);
        // Check-in online (hoje) + check-out digital: o quarto entra em limpeza.
        mock.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                        .header("X-Auth-Token", hospede)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nomeCompleto\":\"Teste Hospede\",\"documento\":\"52998224725\",\"documentoTipo\":\"CPF\","
                                + "\"dataNascimento\":\"1990-01-01\",\"telefone\":\"11999999999\",\"endereco\":\"Rua X\","
                                + "\"acompanhantes\":[],\"horaChegadaPrevista\":\"14:00\",\"pedidosEspeciais\":\"\",\"aceitouTermos\":true}"))
                .andExpect(status().isOk());
        mock.perform(post("/api/reservas/" + reservaId + "/checkout-digital")
                        .header("X-Auth-Token", hospede)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meioPagamento\":\"CARTAO\",\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"lateCheckout\":false}"))
                .andExpect(status().isOk());
        mock.perform(get("/api/quartos/mapa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.numero==405)].emLimpeza", hasItem(true)));
        String recepcao = login("recepcionista@imperialpalace.com");
        mock.perform(post("/api/equipe/limpeza/405/concluir").header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        mock.perform(post("/api/equipe/limpeza/405/concluir")).andExpect(status().isUnauthorized());
        String camareira = login("camareira@imperialpalace.com");
        mock.perform(post("/api/equipe/limpeza/405/concluir").header("X-Auth-Token", camareira))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emLimpeza").value(false))
                .andExpect(jsonPath("$.limpezaMarcadaPor", containsString("Camareira")));
        mock.perform(get("/api/quartos/mapa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.numero==405)].emLimpeza", hasItem(false)));
    }

    @Test
    void comprovanteAposPagamentoTemTodosOsCamposDoQr() throws Exception {
        String hospede = hospedeToken;
        String reservaId = criarReservaPaga(hospede, 402);
        try {
            mock.perform(get("/api/reservas/" + reservaId).header("X-Auth-Token", hospede))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(reservaId))
                    .andExpect(jsonPath("$.quartoNumero").value(402))
                    .andExpect(jsonPath("$.hospedeNome").exists())
                    .andExpect(jsonPath("$.checkin").exists())
                    .andExpect(jsonPath("$.checkout").exists())
                    .andExpect(jsonPath("$.totalGeral").exists())
                    .andExpect(jsonPath("$.valorPago").exists())
                    .andExpect(jsonPath("$.pagoCom").exists())
                    .andExpect(jsonPath("$.chaveDigital").exists())
                    .andExpect(jsonPath("$.status").value("PAGA"));
        } finally {
            cancelarComo(hospede, reservaId);
        }
    }

    @Test
    void checkinAntesDaDataBloqueadoViaApi() throws Exception {
        String hospede = hospedeToken;
        LocalDate ci = LocalDate.now().plusDays(5);
        LocalDate co = LocalDate.now().plusDays(7);
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", hospede)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":402,\"hospedeNome\":\"Teste Hospede\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String id = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
        try {
            mock.perform(post("/api/reservas/" + id + "/pagamento-cartao")
                            .header("X-Auth-Token", hospede)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                    .andExpect(status().isOk());
            String recepcao = login("recepcionista@imperialpalace.com");
            mock.perform(post("/api/reservas/" + id + "/checkin").header("X-Auth-Token", recepcao))
                    .andExpect(status().isConflict());
            mock.perform(post("/api/reservas/" + id + "/checkin-online")
                            .header("X-Auth-Token", hospede)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nomeCompleto\":\"Teste Hospede\",\"documento\":\"52998224725\",\"documentoTipo\":\"CPF\","
                                    + "\"dataNascimento\":\"1990-01-01\",\"telefone\":\"11999999999\",\"endereco\":\"Rua X\","
                                    + "\"acompanhantes\":[],\"horaChegadaPrevista\":\"14:00\",\"pedidosEspeciais\":\"\",\"aceitouTermos\":true}"))
                    .andExpect(status().isConflict());
        } finally {
            cancelarComo(hospede, id);
        }
    }
}
