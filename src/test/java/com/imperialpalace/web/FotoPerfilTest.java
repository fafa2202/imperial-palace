package com.imperialpalace.web;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Foto de perfil e bio (Configurações → Perfil):
 * - upload de foto válida (JPEG) persiste e volta no GET /conta e no login;
 * - tipo inválido (GIF) e foto acima de 5 MB dão 400;
 * - remover a foto (string vazia) volta para vazio (avatar de iniciais);
 * - bio salva no perfil, com limite de 140 caracteres (141 dá 400);
 * - a foto de uma conta não vaza para outra conta (GET /conta alheio);
 * - o painel da equipe mostra a foto do hóspede ao lado do nome.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FotoPerfilTest {

    @Autowired
    private MockMvc mock;

    private static final String SENHA_DEMO = "imperial123";
    private static final String CARTAO_TESTE = "4111111111111111";

    private String hospedeEmail;
    private String hospedeToken;

    @BeforeEach
    void criarHospede() throws Exception {
        hospedeEmail = "foto." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Foto Teste\",\"email\":\"" + hospedeEmail + "\",\"senha\":\"senha123\"}"))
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

    /** JPEG válido gerado em memória (20x20) — dispensa arquivo de fixture. */
    private String jpegValido() throws Exception {
        BufferedImage img = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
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

    @Test
    void uploadFotoValida_persisteEVoltaNoContaELogin() throws Exception {
        String foto = jpegValido();
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + foto + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foto").value(foto));

        mock.perform(get("/api/conta").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foto").value(foto));

        MvcResult login = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + hospedeEmail + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String fotoLogin = com.jayway.jsonpath.JsonPath.read(
                login.getResponse().getContentAsString(), "$.foto");
        assertEquals(foto, fotoLogin);
    }

    @Test
    void uploadFotoSemToken_devolve401() throws Exception {
        mock.perform(post("/api/conta/foto")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + jpegValido() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void uploadFotoTipoInvalido_devolve400() throws Exception {
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadFotoGrandeDemais_devolve400() throws Exception {
        String grande = "data:image/jpeg;base64,"
                + Base64.getEncoder().encodeToString(new byte[6 * 1024 * 1024]);
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + grande + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void removerFoto_voltaVazio() throws Exception {
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + jpegValido() + "\"}"))
                .andExpect(status().isOk());
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foto").value(""));
    }

    @Test
    void bioSalvaNoPerfil_comLimiteDe140() throws Exception {
        String bio140 = "a".repeat(140);
        mock.perform(post("/api/conta/perfil")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Foto Teste\",\"telefone\":\"\",\"documento\":\"\","
                                + "\"documentoTipo\":\"\",\"dataNascimento\":null,\"bio\":\"" + bio140 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value(bio140));

        mock.perform(post("/api/conta/perfil")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Foto Teste\",\"telefone\":\"\",\"documento\":\"\","
                                + "\"documentoTipo\":\"\",\"dataNascimento\":null,\"bio\":\"" + "a".repeat(141) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fotoDeOutraContaNaoVaza() throws Exception {
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + jpegValido() + "\"}"))
                .andExpect(status().isOk());

        String tokenOutro = criarOutroHospede();
        mock.perform(get("/api/conta").header("X-Auth-Token", tokenOutro))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foto").value(""));
    }

    @Test
    void painelEquipeMostraFotoDoHospede() throws Exception {
        String foto = jpegValido();
        mock.perform(post("/api/conta/foto")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + foto + "\"}"))
                .andExpect(status().isOk());

        LocalDate ci = LocalDate.now().plusDays(30);
        LocalDate co = LocalDate.now().plusDays(32);
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":401,\"hospedeNome\":\"Foto Teste\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String reservaId = com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
        mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"" + CARTAO_TESTE + "\",\"parcelas\":1}"))
                .andExpect(status().isOk());

        String tokenRecepcao = login("recepcionista@imperialpalace.com");
        MvcResult painel = mock.perform(get("/api/equipe/painel")
                        .header("X-Auth-Token", tokenRecepcao))
                .andExpect(status().isOk())
                .andReturn();
        List<String> fotos = com.jayway.jsonpath.JsonPath.read(
                painel.getResponse().getContentAsString(),
                "$.reservas[?(@.hospede == 'Foto Teste')].foto");
        assertEquals(1, fotos.size());
        assertTrue(fotos.get(0).startsWith("data:image/jpeg;base64,"));
    }
}
