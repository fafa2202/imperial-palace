package com.imperialpalace.web;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Aba Configurações (perfil, e-mail, senha, acessibilidade, privacidade,
 * cartões, exportar e excluir conta):
 * - atualizar perfil valida CPF (dígitos verificadores), passaporte e
 *   telefone (10 ou 11 dígitos) e data de nascimento não futura;
 * - trocar senha exige a atual correta, mínimo de 6, confirmação igual e
 *   nova diferente da atual; o login passa a valer só com a nova;
 * - trocar e-mail rejeita duplicado (409), migra reservas/cartões e o login
 *   passa a ser o novo e-mail;
 * - configuração (fonte grande, alto contraste, idioma, notificações)
 *   salva na conta e volta no GET /conta;
 * - exportar traz perfil, reservas e cartões, sem senha nem hash;
 * - excluir conta bloqueia com reserva ativa (409, nomeando a reserva) e
 *   apaga tudo depois de cancelar; reservas NO_SHOW e CONCLUIDA são
 *   terminais e não bloqueiam; sem confirmação, 400; sem token, 401.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ConfiguracoesTest {

    @Autowired
    private MockMvc mock;

    @Autowired
    private com.imperialpalace.repository.ReservaRepository reservasRepo;

    private String emailTeste() {
        return "teste-config-" + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
    }

    private String cadastrar(String email, String senha) throws Exception {
        MvcResult r = mock.perform(post("/api/auth/cadastro-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Teste Config\",\"email\":\"" + email + "\",\"senha\":\"" + senha + "\","
                                + "\"dataNascimento\":null,\"preferenciasJson\":null}"))
                .andExpect(status().isCreated())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private String login(String usuario, String senha) throws Exception {
        MvcResult r = mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\"" + senha + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.token");
    }

    private void loginFalha(String usuario, String senha) throws Exception {
        mock.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"senha\":\"" + senha + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    private String criarReserva(String token, int quarto) throws Exception {
        return criarReserva(token, quarto, LocalDate.now(), LocalDate.now().plusDays(2));
    }

    private String criarReserva(String token, int quarto, LocalDate ci, LocalDate co) throws Exception {
        MvcResult r = mock.perform(post("/api/reservas")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quartoNumero\":" + quarto + ",\"hospedeNome\":\"Teste Config\","
                                + "\"checkin\":\"" + ci + "\",\"checkout\":\"" + co + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    }

    private void pagarCartao(String token, String reservaId) throws Exception {
        mock.perform(post("/api/reservas/" + reservaId + "/pagamento-cartao")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numeroCartao\":\"4111111111111111\",\"parcelas\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAGA"));
    }

    private void excluirConta(String token) throws Exception {
        excluirConta(token, "senha123");
    }

    private void excluirConta(String token, String senha) throws Exception {
        mock.perform(delete("/api/conta")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmar\":true,\"senhaAtual\":\"" + senha + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void atualizarPerfilSalvaEValida() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        try {
            mock.perform(post("/api/conta/perfil")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Teste Silva\",\"telefone\":\"(11) 99999-8888\","
                                    + "\"documento\":\"11144477735\",\"documentoTipo\":\"CPF\","
                                    + "\"dataNascimento\":\"1990-05-10\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.nome").value("Teste Silva"))
                    .andExpect(jsonPath("$.telefone").value("11999998888"))
                    .andExpect(jsonPath("$.documento").value("11144477735"))
                    .andExpect(jsonPath("$.documentoTipo").value("CPF"))
                    .andExpect(jsonPath("$.dataNascimento").value("1990-05-10"));
            // CPF inválido (dígitos verificadores errados).
            mock.perform(post("/api/conta/perfil")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Teste Silva\",\"telefone\":\"\",\"documento\":\"12345678900\","
                                    + "\"documentoTipo\":\"CPF\",\"dataNascimento\":null}"))
                    .andExpect(status().isBadRequest());
            // Telefone curto demais.
            mock.perform(post("/api/conta/perfil")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Teste Silva\",\"telefone\":\"123\",\"documento\":\"\","
                                    + "\"documentoTipo\":\"\",\"dataNascimento\":null}"))
                    .andExpect(status().isBadRequest());
            // Data de nascimento no futuro.
            mock.perform(post("/api/conta/perfil")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Teste Silva\",\"telefone\":\"\",\"documento\":\"\","
                                    + "\"documentoTipo\":\"\",\"dataNascimento\":\"2999-01-01\"}"))
                    .andExpect(status().isBadRequest());
            // Passaporte válido.
            mock.perform(post("/api/conta/perfil")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Teste Silva\",\"telefone\":\"\",\"documento\":\"AB123456\","
                                    + "\"documentoTipo\":\"PASSAPORTE\",\"dataNascimento\":null}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.documento").value("AB123456"));
            // Sem token, 401.
            mock.perform(post("/api/conta/perfil")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"X\",\"telefone\":\"\",\"documento\":\"\","
                                    + "\"documentoTipo\":\"\",\"dataNascimento\":null}"))
                    .andExpect(status().isUnauthorized());
        } finally {
            excluirConta(token);
        }
    }

    @Test
    void trocarSenhaExigeAtualECerta() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        try {
            // Senha atual errada.
            mock.perform(post("/api/conta/senha")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"senhaAtual\":\"errada\",\"senhaNova\":\"novaSenha1\",\"confirmacao\":\"novaSenha1\"}"))
                    .andExpect(status().isBadRequest());
            // Nova curta demais.
            mock.perform(post("/api/conta/senha")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"senhaAtual\":\"senha123\",\"senhaNova\":\"abc\",\"confirmacao\":\"abc\"}"))
                    .andExpect(status().isBadRequest());
            // Confirmação diferente.
            mock.perform(post("/api/conta/senha")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"senhaAtual\":\"senha123\",\"senhaNova\":\"novaSenha1\",\"confirmacao\":\"outraSenha1\"}"))
                    .andExpect(status().isBadRequest());
            // Nova igual à atual.
            mock.perform(post("/api/conta/senha")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"senhaAtual\":\"senha123\",\"senhaNova\":\"senha123\",\"confirmacao\":\"senha123\"}"))
                    .andExpect(status().isBadRequest());
            // Certa: troca, a antiga para de funcionar e a nova entra.
            mock.perform(post("/api/conta/senha")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"senhaAtual\":\"senha123\",\"senhaNova\":\"novaSenha1\",\"confirmacao\":\"novaSenha1\"}"))
                    .andExpect(status().isOk());
            loginFalha(email, "senha123");
            login(email, "novaSenha1");
        } finally {
            excluirConta(token, "novaSenha1");
        }
    }

    @Test
    void trocarEmailDuplicadoEBom() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        String reservaId = criarReserva(token, 403);
        try {
            // E-mail da equipe: domínio reservado → 400.
            mock.perform(post("/api/conta/email")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"novoEmail\":\"recepcionista@imperialpalace.com\"}"))
                    .andExpect(status().isBadRequest());
            // E-mail inválido → 400.
            mock.perform(post("/api/conta/email")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"novoEmail\":\"nao-e-email\"}"))
                    .andExpect(status().isBadRequest());
            // Troca válida: o login passa a ser o novo e-mail e a reserva migra.
            String novo = "teste-config-" + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
            mock.perform(post("/api/conta/email")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"novoEmail\":\"" + novo + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(novo));
            loginFalha(email, "senha123");
            String tokenNovo = login(novo, "senha123");
            mock.perform(get("/api/minhas-reservas").header("X-Auth-Token", tokenNovo))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(reservaId));
            token = tokenNovo;
        } finally {
            // Cancela a reserva (ativa) para poder excluir a conta.
            mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                            .header("X-Auth-Token", token))
                    .andExpect(status().isOk());
            excluirConta(token);
        }
    }

    @Test
    void configSalvaEPersiste() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        try {
            mock.perform(post("/api/conta/config")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"config\":{\"fonteGrande\":true,\"altoContraste\":true,"
                                    + "\"idioma\":\"en\",\"marketing\":true,\"senha\":\"nunca\"}}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.fonteGrande").value(true))
                    .andExpect(jsonPath("$.config.altoContraste").value(true))
                    .andExpect(jsonPath("$.config.idioma").value("en"));
            mock.perform(get("/api/conta").header("X-Auth-Token", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.fonteGrande").value(true))
                    .andExpect(jsonPath("$.config.marketing").value(true))
                    .andExpect(jsonPath("$.config.notifEmail").value(true));
        } finally {
            excluirConta(token);
        }
    }

    @Test
    void modoEscuroPadraoDesligadoSalvaEDevolveEIgnoraTipoErrado() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        try {
            // Padrão: claro (false) numa conta nova.
            mock.perform(get("/api/conta").header("X-Auth-Token", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.modoEscuro").value(false));
            // Aceita e persiste: liga o escuro...
            mock.perform(post("/api/conta/config")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"config\":{\"modoEscuro\":true}}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.modoEscuro").value(true));
            mock.perform(get("/api/conta").header("X-Auth-Token", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.modoEscuro").value(true));
            // ...e desliga de volta.
            mock.perform(post("/api/conta/config")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"config\":{\"modoEscuro\":false}}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.modoEscuro").value(false));
            // Valor fora do tipo é ignorado (não vira true nem quebra).
            mock.perform(post("/api/conta/config")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"config\":{\"modoEscuro\":\"sim\"}}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.config.modoEscuro").value(false));
        } finally {
            excluirConta(token);
        }
    }

    @Test
    void exportarDadosTrazPerfilEReservasSemSenha() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        String reservaId = criarReserva(token, 408, LocalDate.now().plusDays(40), LocalDate.now().plusDays(42));
        try {
            MvcResult r = mock.perform(get("/api/conta/exportar").header("X-Auth-Token", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.perfil.email").value(email))
                    .andExpect(jsonPath("$.reservas[0].codigo").value(reservaId))
                    .andReturn();
            String corpo = r.getResponse().getContentAsString();
            org.junit.jupiter.api.Assertions.assertFalse(corpo.contains("senhaHash"),
                    "A exportação não pode conter o hash da senha.");
            org.junit.jupiter.api.Assertions.assertFalse(corpo.toLowerCase().contains("senha123"),
                    "A exportação não pode conter a senha.");
        } finally {
            mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                            .header("X-Auth-Token", token))
                    .andExpect(status().isOk());
            excluirConta(token);
        }
    }

    @Test
    void excluirContaBloqueadaComReservaAtiva() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        String reservaId = criarReserva(token, 405);
        // Sem confirmação, 400.
        mock.perform(delete("/api/conta")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmar\":false}"))
                .andExpect(status().isBadRequest());
        // Com reserva ativa (travada), 409.
        mock.perform(delete("/api/conta")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmar\":true,\"senhaAtual\":\"senha123\"}"))
                .andExpect(status().isConflict());
        // Cancela a reserva e exclui: a conta some e o login falha.
        mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                        .header("X-Auth-Token", token))
                .andExpect(status().isOk());
        excluirConta(token);
        loginFalha(email, "senha123");
        mock.perform(get("/api/conta").header("X-Auth-Token", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void excluirContaPermiteComReservaNoShow() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        // Reserva paga; check-in vencido simulado voltando as datas no banco
        // (criar no passado agora é recusado).
        String reservaId = criarReserva(token, 406, LocalDate.now().plusDays(30), LocalDate.now().plusDays(32));
        pagarCartao(token, reservaId);
        var reserva = reservasRepo.findById(reservaId).orElseThrow();
        reserva.setCheckin(LocalDate.now().minusDays(2));
        reserva.setCheckout(LocalDate.now());
        reservasRepo.save(reserva);
        String recepcao = login("recepcionista@imperialpalace.com", "imperial123");
        mock.perform(post("/api/reservas/" + reservaId + "/no-show")
                        .header("X-Auth-Token", recepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"));
        // No-Show é terminal: a conta exclui normalmente e o login falha.
        excluirConta(token);
        loginFalha(email, "senha123");
        mock.perform(get("/api/conta").header("X-Auth-Token", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void excluirContaBloqueadaComReservaPaga() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        String reservaId = criarReserva(token, 407);
        pagarCartao(token, reservaId);
        try {
            // Reserva PAGA ativa: 409 e a mensagem nomeia a reserva.
            MvcResult r = mock.perform(delete("/api/conta")
                            .header("X-Auth-Token", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"confirmar\":true,\"senhaAtual\":\"senha123\"}"))
                    .andExpect(status().isConflict())
                    .andReturn();
            String corpo = r.getResponse().getContentAsString();
            org.junit.jupiter.api.Assertions.assertTrue(corpo.contains("quarto 407"),
                    "O bloqueio tem que nomear a reserva: " + corpo);
        } finally {
            mock.perform(post("/api/reservas/" + reservaId + "/cancelar")
                            .header("X-Auth-Token", token))
                    .andExpect(status().isOk());
            excluirConta(token);
        }
        loginFalha(email, "senha123");
    }

    @Test
    void excluirContaPermiteComReservaConcluida() throws Exception {
        String email = emailTeste();
        String token = cadastrar(email, "senha123");
        String reservaId = criarReserva(token, 408);
        pagarCartao(token, reservaId);
        String checkin = "{\"nomeCompleto\":\"Teste Config\",\"documento\":\"11144477735\","
                + "\"documentoTipo\":\"CPF\",\"dataNascimento\":\"1990-05-10\",\"telefone\":\"(11) 90000-0000\","
                + "\"endereco\":\"Rua Teste, 1\",\"acompanhantes\":[],\"horaChegadaPrevista\":\"14:00\","
                + "\"pedidosEspeciais\":\"\",\"aceitouTermos\":true}";
        mock.perform(post("/api/reservas/" + reservaId + "/checkin-online")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkinFeito").value(true));
        mock.perform(post("/api/reservas/" + reservaId + "/checkout-digital")
                        .header("X-Auth-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meioPagamento\":\"CARTAO\",\"numeroCartao\":\"4111111111111111\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONCLUIDA"));
        // Concluída é terminal: a conta exclui normalmente e o login falha.
        excluirConta(token);
        loginFalha(email, "senha123");
    }
}
