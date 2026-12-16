package com.imperialpalace.web;

import com.imperialpalace.model.StoryChat;
import com.imperialpalace.repository.StoryChatRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Chat ao vivo (§44):
 * - sem login é 401; hóspede lista os 4 canais; envia texto e foto para a
 *   Recepção; foto inválida e mensagem vazia dão 400;
 * - a equipe só vê e responde a fila do seu canal (Concierge não vê a
 *   conversa da Recepção; Camareira não tem canal); a bolinha de não
 *   lidas aparece e some ao marcar como lida;
 * - outro hóspede não lê nem marca como lida a conversa alheia (403);
 * - story: postar, ver na lista, expirar em 24h, autor apaga o próprio,
 *   outro hóspede não apaga (403), equipe apaga qualquer um;
 * - equipe remove mensagem imprópria; hóspede não remove mensagem (403).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ChatAoVivoTest {

    @Autowired
    private MockMvc mock;

    @Autowired
    private StoryChatRepository storiesRepo;

    private static final String SENHA_DEMO = "imperial123";

    private String hospedeEmail;
    private String hospedeToken;

    @BeforeEach
    void criarHospede() throws Exception {
        hospedeEmail = "chat." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Chat Teste\",\"email\":\"" + hospedeEmail + "\",\"senha\":\"senha123\"}"))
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

    /** JPEG válido gerado em memória (20x20) — dispensa arquivo de fixture. */
    private String jpegValido() throws Exception {
        BufferedImage img = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private String enviarMensagemHospede(String canal, String texto) throws Exception {
        MvcResult r = mock.perform(post("/api/chat/conversas/" + canal + "/mensagens")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"" + texto + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return r.getResponse().getContentAsString();
    }

    @Test
    void semLoginDa401() throws Exception {
        mock.perform(get("/api/chat/conversas")).andExpect(status().isUnauthorized());
        mock.perform(get("/api/chat/stories")).andExpect(status().isUnauthorized());
        mock.perform(get("/api/chat/equipe/conversas")).andExpect(status().isUnauthorized());
    }

    @Test
    void hospedeListaOs4Canais() throws Exception {
        mock.perform(get("/api/chat/conversas").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].canal").value("RECEPCAO"))
                .andExpect(jsonPath("$[1].canal").value("CONCIERGE"))
                .andExpect(jsonPath("$[2].canal").value("SPA"))
                .andExpect(jsonPath("$[3].canal").value("RESTAURANTE"))
                .andExpect(jsonPath("$[0].naoLidas").value(0));
    }

    @Test
    void enviarTextoEFotoParaRecepcao() throws Exception {
        String json = enviarMensagemHospede("RECEPCAO", "Ola, preciso de toalhas!");
        assertTrue(json.contains("Ola, preciso de toalhas!"));
        assertTrue(json.contains("\"remetenteTipo\":\"HOSPEDE\""));

        String foto = jpegValido();
        mock.perform(post("/api/chat/conversas/SPA/mensagens")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"\",\"foto\":\"" + foto + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foto").value(foto));

        // Prévia da lista mostra o texto da última mensagem.
        mock.perform(get("/api/chat/conversas").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ultimaMensagem").value("Ola, preciso de toalhas!"));
    }

    @Test
    void mensagemVaziaEFotoInvalidaDao400() throws Exception {
        mock.perform(post("/api/chat/conversas/RECEPCAO/mensagens")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mock.perform(post("/api/chat/conversas/RECEPCAO/mensagens")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"oi\",\"foto\":\"data:image/gif;base64,R0lGODdh\"}"))
                .andExpect(status().isBadRequest());
        mock.perform(post("/api/chat/conversas/CANAL_INVENTADO/mensagens")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"oi\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void equipeRespondeSoNoSeuCanalENaoLidasFuncionam() throws Exception {
        enviarMensagemHospede("RECEPCAO", "Preciso de um ferro de passar.");
        String recepcao = login("recepcionista");
        String concierge = login("concierge");

        // Recepção vê a conversa na fila; Concierge não vê nada dela.
        MvcResult fila = mock.perform(get("/api/chat/equipe/conversas").header("X-Auth-Token", recepcao))
                .andExpect(status().isOk()).andReturn();
        String filaJson = fila.getResponse().getContentAsString();
        assertTrue(filaJson.contains("Preciso de um ferro de passar."));
        String filaConcierge = mock.perform(get("/api/chat/equipe/conversas").header("X-Auth-Token", concierge))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(!filaConcierge.contains("Preciso de um ferro de passar."));

        String conversaId = ((java.util.List<String>) com.jayway.jsonpath.JsonPath.read(filaJson,
                "$[?(@.hospedeEmail=='" + hospedeEmail + "')].conversaId")).get(0);

        // Concierge não abre nem responde a conversa da Recepção.
        mock.perform(get("/api/chat/equipe/conversas/" + conversaId).header("X-Auth-Token", concierge))
                .andExpect(status().isForbidden());
        mock.perform(post("/api/chat/equipe/conversas/" + conversaId + "/mensagens")
                        .header("X-Auth-Token", concierge)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"oi\"}"))
                .andExpect(status().isForbidden());

        // Recepção responde; o hóspede passa a ter 1 não lida na Recepção.
        mock.perform(post("/api/chat/equipe/conversas/" + conversaId + "/mensagens")
                        .header("X-Auth-Token", recepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texto\":\"Já estou levando o ferro!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remetenteTipo").value("EQUIPE"));
        mock.perform(get("/api/chat/conversas").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].naoLidas").value(1));

        // Hóspede abre a conversa e marca como lida: bolinha some.
        mock.perform(get("/api/chat/conversas/RECEPCAO").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensagens.length()").value(2));
        mock.perform(post("/api/chat/conversas/" + conversaId + "/ler").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lidas").value(1));
        mock.perform(get("/api/chat/conversas").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].naoLidas").value(0));
    }

    @Test
    void outroHospedeNaoLeConversaAlheia() throws Exception {
        enviarMensagemHospede("SPA", "Quero marcar uma massagem.");
        String conversaId = com.jayway.jsonpath.JsonPath.read(
                mock.perform(get("/api/chat/conversas").header("X-Auth-Token", hospedeToken))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$[2].conversaId");
        String outroToken = criarOutroHospede();
        // Marcar como lida e apagar mensagem na conversa de outro hóspede dão 403.
        mock.perform(post("/api/chat/conversas/" + conversaId + "/ler").header("X-Auth-Token", outroToken))
                .andExpect(status().isForbidden());
        mock.perform(delete("/api/chat/mensagens/1").header("X-Auth-Token", outroToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void cargoSemCanalNaoEntraNoChat() throws Exception {
        String camareira = login("camareira");
        mock.perform(get("/api/chat/meu-canal").header("X-Auth-Token", camareira))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canal").value(""));
        mock.perform(get("/api/chat/equipe/conversas").header("X-Auth-Token", camareira))
                .andExpect(status().isForbidden());
        // Cada canal tem o seu cargo.
        assertEquals("RECEPCAO", com.jayway.jsonpath.JsonPath.read(
                mock.perform(get("/api/chat/meu-canal").header("X-Auth-Token", login("recepcionista")))
                        .andReturn().getResponse().getContentAsString(), "$.canal"));
        assertEquals("CONCIERGE", com.jayway.jsonpath.JsonPath.read(
                mock.perform(get("/api/chat/meu-canal").header("X-Auth-Token", login("concierge")))
                        .andReturn().getResponse().getContentAsString(), "$.canal"));
        assertEquals("SPA", com.jayway.jsonpath.JsonPath.read(
                mock.perform(get("/api/chat/meu-canal").header("X-Auth-Token", login("gerente.spa")))
                        .andReturn().getResponse().getContentAsString(), "$.canal"));
        assertEquals("RESTAURANTE", com.jayway.jsonpath.JsonPath.read(
                mock.perform(get("/api/chat/meu-canal").header("X-Auth-Token", login("garcom")))
                        .andReturn().getResponse().getContentAsString(), "$.canal"));
    }

    @Test
    void storyPostarVerApagar() throws Exception {
        String foto = jpegValido();
        MvcResult criado = mock.perform(post("/api/chat/stories")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + foto + "\",\"legenda\":\"Pôr do sol na piscina!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.legenda").value("Pôr do sol na piscina!"))
                .andReturn();
        String storyId = com.jayway.jsonpath.JsonPath.read(criado.getResponse().getContentAsString(), "$.id");

        // Outro hóspede vê o story na linha de cima.
        mock.perform(get("/api/chat/stories").header("X-Auth-Token", criarOutroHospede()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].legenda").value("Pôr do sol na piscina!"));

        // Outro hóspede não apaga story alheio; o autor apaga o próprio.
        mock.perform(delete("/api/chat/stories/" + storyId).header("X-Auth-Token", criarOutroHospede()))
                .andExpect(status().isForbidden());
        mock.perform(delete("/api/chat/stories/" + storyId).header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk());
        mock.perform(get("/api/chat/stories").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void storyExpiradoNaoApareceEEquipeApagaQualquerUm() throws Exception {
        // Story com validade vencida (gravado direto) não entra na lista.
        StoryChat velho = new StoryChat(UUID.randomUUID().toString(), hospedeEmail, "Chat Teste",
                jpegValido(), "Velho", Instant.now().minusSeconds(90000), Instant.now().minusSeconds(3600));
        storiesRepo.save(velho);
        String lista = mock.perform(get("/api/chat/stories").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(!lista.contains("Velho"), "story expirado não aparece: " + lista);
        assertTrue(!lista.contains("autorEmail"), "stories não expõem e-mail do autor");

        // Story novo: Recepção remove; camareira não.
        MvcResult criado = mock.perform(post("/api/chat/stories")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + jpegValido() + "\",\"legenda\":\"Para remover\"}"))
                .andExpect(status().isCreated()).andReturn();
        String storyId = com.jayway.jsonpath.JsonPath.read(criado.getResponse().getContentAsString(), "$.id");
        mock.perform(delete("/api/chat/stories/" + storyId).header("X-Auth-Token", login("camareira")))
                .andExpect(status().isForbidden());
        mock.perform(delete("/api/chat/stories/" + storyId).header("X-Auth-Token", login("recepcionista")))
                .andExpect(status().isOk());
        mock.perform(get("/api/chat/stories").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void excluirContaApagaConversasEStories() throws Exception {
        enviarMensagemHospede("RECEPCAO", "Mensagem que deve sumir com a conta.");
        mock.perform(post("/api/chat/stories")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"" + jpegValido() + "\",\"legenda\":\"Story que deve sumir\"}"))
                .andExpect(status().isCreated());
        // A conta exclui (sem reserva ativa) e o chat some junto.
        mock.perform(delete("/api/conta").header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmar\":true,\"senhaAtual\":\"senha123\"}"))
                .andExpect(status().isOk());
        String recepcao = login("recepcionista");
        String fila = mock.perform(get("/api/chat/equipe/conversas").header("X-Auth-Token", recepcao))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(!fila.contains(hospedeEmail));
        mock.perform(get("/api/chat/stories").header("X-Auth-Token", recepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.autorEmail=='" + hospedeEmail + "')]").doesNotExist());
    }

    @Test
    void storySemFotoDa400() throws Exception {
        mock.perform(post("/api/chat/stories")
                        .header("X-Auth-Token", hospedeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foto\":\"\",\"legenda\":\"sem foto\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void equipeRemoveMensagemHospedeNaoRemove() throws Exception {
        enviarMensagemHospede("CONCIERGE", "Mensagem para remover.");
        String recepcao = login("recepcionista");
        String concierge = login("concierge");
        MvcResult fila = mock.perform(get("/api/chat/equipe/conversas").header("X-Auth-Token", concierge))
                .andExpect(status().isOk()).andReturn();
        String conversaId = ((java.util.List<String>) com.jayway.jsonpath.JsonPath.read(
                fila.getResponse().getContentAsString(),
                "$[?(@.hospedeEmail=='" + hospedeEmail + "')].conversaId")).get(0);
        Number mensagemId = com.jayway.jsonpath.JsonPath.read(
                mock.perform(get("/api/chat/equipe/conversas/" + conversaId).header("X-Auth-Token", concierge))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.mensagens[0].id");
        // Recepção (outro canal) não remove; Concierge remove; some dos dois lados.
        mock.perform(delete("/api/chat/mensagens/" + mensagemId).header("X-Auth-Token", recepcao))
                .andExpect(status().isForbidden());
        mock.perform(delete("/api/chat/mensagens/" + mensagemId).header("X-Auth-Token", concierge))
                .andExpect(status().isOk());
        mock.perform(get("/api/chat/conversas/CONCIERGE").header("X-Auth-Token", hospedeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensagens.length()").value(0));
        // Hóspede não remove mensagem (rota só da equipe).
        mock.perform(delete("/api/chat/mensagens/" + mensagemId).header("X-Auth-Token", hospedeToken))
                .andExpect(status().isForbidden());
    }
}
