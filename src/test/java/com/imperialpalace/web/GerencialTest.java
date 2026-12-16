package com.imperialpalace.web;

import com.imperialpalace.TestClockConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Terceira revisão de qualidade — endpoints gerenciais e de cancelamento/manutencão:
 * - /admin/kpis e /admin/auditoria: 401 sem token, 403 para Recepção e
 *   Governança, 200 para Gerente Geral e Proprietário;
 * - /admin/politica-cancelamento: leitura para quem vê o financeiro,
 *   escrita só do Gerente Geral;
 * - /reservas/{id}/previsao-cancelamento: multa 0 a 5 dias, 403 de outro
 *   hóspede;
 * - /reservas/{id}/no-show: 403 para hóspede, 200 para a Recepção;
 * - /equipe/manutencao/*: 403 para hóspede, 200 para a Governança, e o
 *   quarto some dos quartos livres até a limpeza ser concluída.
 * Relógio fixo em 12/11/2026; tudo é revertido no fim de cada teste.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(TestClockConfig.Fixo.class)
class GerencialTest {

    @Autowired
    private MockMvc mock;

    @Autowired
    private com.imperialpalace.repository.ReservaRepository reservasRepo;

    private static final String SENHA_DEMO = "imperial123";
    private static final String CARTAO_TESTE = "4111111111111111";
    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    private String hospedeToken;
    private String hospedeEmail;

    @BeforeEach
    void criarHospede() throws Exception {
        hospedeEmail = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        String email = hospedeEmail;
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

    private String criarReservaPaga(String token, int quarto, LocalDate ci, LocalDate co) throws Exception {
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
    void kpisEAuditoriaSoGerenteGeralEProprietario() throws Exception {
        mock.perform(get("/api/admin/kpis")).andExpect(status().isUnauthorized());
        mock.perform(get("/api/admin/auditoria")).andExpect(status().isUnauthorized());
        String recepcao = login("recepcionista@imperialpalace.com");
        mock.perform(get("/api/admin/kpis").header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/admin/auditoria").header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        String governanca = login("governanta@imperialpalace.com");
        mock.perform(get("/api/admin/kpis").header("X-Auth-Token", governanca))
                .andExpect(status().isForbidden());
        mock.perform(get("/api/admin/auditoria").header("X-Auth-Token", governanca))
                .andExpect(status().isForbidden());
        String gg = login("gerente.geral@imperialpalace.com");
        mock.perform(get("/api/admin/kpis?periodo=hoje").header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxaOcupacao").exists())
                .andExpect(jsonPath("$.reservasAtivas").exists())
                .andExpect(jsonPath("$.reservasCanceladas").exists())
                .andExpect(jsonPath("$.receita").exists())
                .andExpect(jsonPath("$.periodo").value("hoje"));
        mock.perform(get("/api/admin/auditoria").header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        String proprietario = login("proprietario@imperialpalace.com");
        mock.perform(get("/api/admin/kpis?periodo=mes").header("X-Auth-Token", proprietario))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodo").value("mes"));
    }

    @Test
    void politicaCancelamentoLeituraFinanceiroEscritaSoGg() throws Exception {
        String recepcao = login("recepcionista@imperialpalace.com");
        mock.perform(get("/api/admin/politica-cancelamento").header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        mock.perform(put("/api/admin/politica-cancelamento").header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"janelaGratuitaHoras\":24,\"modoMulta\":\"DIARIA\"}"))
                .andExpect(status().isForbidden());
        String gg = login("gerente.geral@imperialpalace.com");
        mock.perform(get("/api/admin/politica-cancelamento").header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.janelaGratuitaHoras").value(48))
                .andExpect(jsonPath("$.modoMulta").value("DIARIA"));
        mock.perform(put("/api/admin/politica-cancelamento").header("X-Auth-Token", gg)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"janelaGratuitaHoras\":72,\"modoMulta\":\"PERCENTUAL\",\"percentualMulta\":25}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.janelaGratuitaHoras").value(72))
                .andExpect(jsonPath("$.modoMulta").value("PERCENTUAL"));
        mock.perform(get("/api/admin/politica-cancelamento").header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.janelaGratuitaHoras").value(72));
    }

    @Test
    void previsaoCancelamentoMostraMultaZeroCincoDiasAntes() throws Exception {
        String id = criarReservaPaga(hospedeToken, 402, DIA.plusDays(5), DIA.plusDays(7));
        mock.perform(get("/api/reservas/" + id + "/previsao-cancelamento")
                        .header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gratuita").value(true))
                .andExpect(jsonPath("$.multa").value(0))
                .andExpect(jsonPath("$.valorLiquido").value(1716.0));
        mock.perform(get("/api/reservas/" + id + "/previsao-cancelamento"))
                .andExpect(status().isUnauthorized());
        // Outro hóspede não vê a prévia da reserva de outra pessoa.
        String outroEmail = "outro." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Outro\",\"email\":\"" + outroEmail + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String outroToken = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
        mock.perform(get("/api/reservas/" + id + "/previsao-cancelamento")
                        .header("X-Auth-Token", outroToken))
                .andExpect(status().isForbidden());
        // Cancelar de verdade confirma a multa zero no corpo da reserva.
        mock.perform(post("/api/reservas/" + id + "/cancelar").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"))
                .andExpect(jsonPath("$.multaCancelamento").value(0))
                .andExpect(jsonPath("$.reembolsoRegistrado").value(1716.0));
    }

    @Test
    void previsaoCancelamentoConsultaSemLogin() throws Exception {
        String id = criarReservaPaga(hospedeToken, 402, DIA.plusDays(1), DIA.plusDays(3));
        mock.perform(get("/api/reservas/consultar/previsao-cancelamento?codigo=" + id + "&email=" + hospedeEmail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gratuita").value(false))
                .andExpect(jsonPath("$.multa").value(1029.6))
                .andExpect(jsonPath("$.valorLiquido").value(1029.6));
        mock.perform(get("/api/reservas/consultar/previsao-cancelamento?codigo=" + id + "&email=errado@exemplo.com"))
                .andExpect(status().isNotFound());
    }

    @Test
    void noShowPelaRecepcaoLiberaQuarto() throws Exception {
        String id = criarReservaPaga(hospedeToken, 404, DIA, DIA.plusDays(2));
        var reserva = reservasRepo.findById(id).orElseThrow();
        reserva.setCheckin(DIA.minusDays(2));
        reserva.setCheckout(DIA);
        reservasRepo.save(reserva);
        mock.perform(post("/api/reservas/" + id + "/no-show").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isForbidden());
        String recepcao = login("recepcionista@imperialpalace.com");
        mock.perform(post("/api/reservas/" + id + "/no-show").header("X-Auth-Token", recepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"))
                .andExpect(jsonPath("$.multaCancelamento").value(1375.0))
                .andExpect(jsonPath("$.reembolsoRegistrado").value(1650.0));
        // O quarto já aparece livre para os mesmos dias.
        mock.perform(get("/api/quartos/livres?checkin=" + DIA + "&checkout=" + DIA.plusDays(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.numero==404)]").exists());
    }

    @Test
    void manutencaoEscondeQuartoEEcancelaVaiParaLimpeza() throws Exception {
        String governanca = login("governanta@imperialpalace.com");
        mock.perform(post("/api/equipe/manutencao/403/iniciar").header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"teste\"}"))
                .andExpect(status().isForbidden());
        mock.perform(post("/api/equipe/manutencao/403/iniciar").header("X-Auth-Token", governanca)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Ar-condicionado\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emManutencao").value(true))
                .andExpect(jsonPath("$.manutencaoMotivo").value("Ar-condicionado"));
        // O quarto some dos quartos livres.
        mock.perform(get("/api/quartos/livres?checkin=" + DIA + "&checkout=" + DIA.plusDays(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.numero==403)]").doesNotExist());
        // Reserva direta no quarto em manutenção → 409.
        mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":403,\"hospedeNome\":\"Teste Hospede\","
                                + "\"checkin\":\"" + DIA.plusDays(3) + "\",\"checkout\":\"" + DIA.plusDays(5) + "\"}"))
                .andExpect(status().isConflict());
        mock.perform(post("/api/equipe/manutencao/403/encerrar").header("X-Auth-Token", governanca))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emManutencao").value(false))
                .andExpect(jsonPath("$.emLimpeza").value(true));
        mock.perform(post("/api/equipe/limpeza/403/concluir").header("X-Auth-Token", governanca))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emLimpeza").value(false));
        mock.perform(get("/api/quartos/livres?checkin=" + DIA + "&checkout=" + DIA.plusDays(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.numero==403)]").exists());
    }

    @Test
    void auditoriaRegistraMudancaDeTarifa() throws Exception {
        String gg = login("gerente.geral@imperialpalace.com");
        mock.perform(put("/api/admin/quartos/402")
                        .header("X-Auth-Token", gg)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"diaria\":810.0}"))
                .andExpect(status().isOk());
        mock.perform(get("/api/admin/auditoria").header("X-Auth-Token", gg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.acao=='MUDANCA_TARIFA' && @.entidade=='quarto:402')]").exists())
                .andExpect(jsonPath("$[?(@.acao=='MUDANCA_TARIFA' && @.usuario=='gerente.geral@imperialpalace.com')]").exists());
    }
}
