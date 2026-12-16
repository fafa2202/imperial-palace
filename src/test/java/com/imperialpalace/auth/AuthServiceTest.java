package com.imperialpalace.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.imperialpalace.TestClockConfig;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.service.HotelService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Login por cargo (demonstração), agora com banco H2 e hash BCrypt:
 * 1) camareira não recebe nenhum valor financeiro no painel;
 * 2) cliente não recebe o painel da equipe;
 * 3) login só aceita a senha de demonstração;
 * 4) direção vê os indicadores;
 * 5) senha da equipe fica só como hash BCrypt, nunca em texto claro;
 * 6) conta de cliente persiste no banco.
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class AuthServiceTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private AuthService auth;
    @Autowired
    private HotelService hotel;

    private HotelService hotelComReservaPaga() {
        Reserva reserva = hotel.criarReserva(402, "Fabiano", DIA, DIA.plusDays(2));
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        hotel.lancarConsumo(reserva.getId(), "Água — frigobar", new java.math.BigDecimal("8.00"));
        return hotel;
    }

    @Test
    void camareiraNaoVeValoresFinanceiros() throws Exception {
        HotelService hotel = hotelComReservaPaga();
        Usuario camareira = auth.buscarConta("camareira@imperialpalace.com").orElseThrow();

        Map<String, Object> painel = auth.meuPainel(camareira, hotel);
        String serializado = json.writeValueAsString(painel);

        assertFalse(serializado.contains("R$"),
                "painel da camareira não pode conter valores em reais: " + serializado);
        assertFalse(painel.containsKey("indicadores"), "camareira não vê indicadores");
        assertFalse(painel.containsKey("caixa"), "camareira não vê caixa");
        assertFalse(painel.containsKey("reservas"), "camareira não vê a lista de reservas com valores");
        assertTrue(camareira.permissoes().contains("ver_limpeza"));
        assertFalse(camareira.permissoes().contains("ver_financeiro"));
    }

    @Test
    void mensageiroTambemNaoVeValoresFinanceiros() throws Exception {
        HotelService hotel = hotelComReservaPaga();
        Usuario mensageiro = auth.buscarConta("mensageiro@imperialpalace.com").orElseThrow();

        String serializado = json.writeValueAsString(auth.meuPainel(mensageiro, hotel));
        assertFalse(serializado.contains("R$"),
                "painel do mensageiro não pode conter valores em reais: " + serializado);
        assertFalse(serializado.contains("402 para o 405"),
                "sem tarefa inventada de malas: " + serializado);
    }

    @Test
    void clienteNaoVePainelDaEquipe() {
        HotelService hotel = hotelComReservaPaga();
        // Sem conta demo: o teste cria a sua própria conta de hóspede.
        String email = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Cliente Teste", email, "senha123");
        Usuario cliente = auth.buscarConta(email).orElseThrow();

        Map<String, Object> painel = auth.meuPainel(cliente, hotel);

        assertEquals("cliente", painel.get("tipo"));
        assertFalse(painel.containsKey("reservas"), "cliente não vê a lista de reservas da equipe");
        assertFalse(painel.containsKey("indicadores"), "cliente não vê indicadores");
        assertFalse(painel.containsKey("caixa"), "cliente não vê caixa");
        assertFalse(painel.containsKey("alertas"), "cliente não vê alertas da equipe");
        assertFalse(cliente.permissoes().contains("ver_painel_equipe"));
    }

    @Test
    void loginSoAceitaSenhaDeDemonstracao() {
        assertTrue(auth.login("camareira@imperialpalace.com", "imperial123").isPresent(), "senha demo deve entrar");
        assertTrue(auth.login("proprietario@imperialpalace.com", "imperial123").isPresent());
        // Hóspede entra com a sua própria senha, não com a senha de demonstração.
        String emailHospede = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Cliente Teste", emailHospede, "senha123");
        assertTrue(auth.login(emailHospede, "senha123").isPresent(), "hóspede entra com a senha dele");
        assertFalse(auth.login(emailHospede, "imperial123").isPresent(), "senha demo não entra na conta de hóspede");
        assertFalse(auth.login("camareira@imperialpalace.com", "senha-errada").isPresent(), "senha errada não entra");
        assertFalse(auth.login("camareira@imperialpalace.com", null).isPresent());
        assertFalse(auth.login("cargo-que-nao-existe@imperialpalace.com", "imperial123").isPresent());

        // Sessão: token válido identifica o usuário; logout invalida.
        AuthService.Sessao sessao = auth.login("gerente.financeiro@imperialpalace.com", "imperial123").orElseThrow();
        assertEquals("Gerente Financeiro", auth.validarToken(sessao.token()).orElseThrow().cargo());
        auth.logout(sessao.token());
        assertTrue(auth.validarToken(sessao.token()).isEmpty(), "após logout o token não vale mais");
        assertTrue(auth.validarToken("token-invalido").isEmpty());
    }

    @Test
    void proprietarioEGerenteGeralVeemIndicadores() {
        HotelService hotel = hotelComReservaPaga();

        for (String usuario : new String[]{"proprietario@imperialpalace.com", "gerente.geral@imperialpalace.com"}) {
            Usuario u = auth.buscarConta(usuario).orElseThrow();
            Map<String, Object> painel = auth.meuPainel(u, hotel);
            assertEquals("direcao", painel.get("tipo"));
            @SuppressWarnings("unchecked")
            Map<String, Object> indicadores = (Map<String, Object>) painel.get("indicadores");
            // Indicadores REAIS (nada de 80%/R$ 500 inventados).
            assertTrue(indicadores.containsKey("Ocupação hoje"));
            assertTrue(indicadores.containsKey("Receita no mês"));
            assertFalse(indicadores.containsValue("80%"));
        }
    }

    @Test
    void todosOs34CargosExistemComAcessoIndividualPorEmail() {
        // 34 cargos, um e-mail por cargo (não há mais conta demo de hóspede).
        String[] emails = {
                "proprietario@imperialpalace.com", "administrador@imperialpalace.com",
                "gerente.geral@imperialpalace.com",
                "gerente.operacoes@imperialpalace.com", "gerente.recepcao@imperialpalace.com",
                "recepcionista@imperialpalace.com", "concierge@imperialpalace.com",
                "mensageiro@imperialpalace.com", "telefonista@imperialpalace.com",
                "governanta@imperialpalace.com", "camareira@imperialpalace.com",
                "auxiliar.limpeza@imperialpalace.com", "encarregado.lavanderia@imperialpalace.com",
                "gerente.aeb@imperialpalace.com", "chef.cozinha@imperialpalace.com",
                "cozinheiro@imperialpalace.com", "garcom@imperialpalace.com",
                "barman@imperialpalace.com", "gerente.spa@imperialpalace.com",
                "massoterapeuta@imperialpalace.com", "esteticista@imperialpalace.com",
                "recepcionista.spa@imperialpalace.com", "gerente.financeiro@imperialpalace.com", "financeiro@imperialpalace.com",
                "contador@imperialpalace.com", "analista.compras@imperialpalace.com",
                "rh@imperialpalace.com", "gerente.manutencao@imperialpalace.com",
                "tecnico.manutencao@imperialpalace.com", "piscineiro@imperialpalace.com",
                "chefe.seguranca@imperialpalace.com", "vigilante@imperialpalace.com",
                "instrutor.academia@imperialpalace.com", "recreacionista@imperialpalace.com"};
        assertEquals(34, emails.length);
        for (String email : emails) {
            assertTrue(auth.login(email, "imperial123").isPresent(),
                    "acesso individual de demonstração deveria existir: " + email);
        }
    }

    @Test
    void slugDoCargoEntraMasNaoHaListaDeContas() {
        // Digitar só o slug completa o domínio (igual ao site ao vivo).
        AuthService.Sessao sessao = auth.login("camareira", "imperial123").orElseThrow();
        assertEquals("Camareira", sessao.usuario().cargo());
        assertEquals("Governança", sessao.usuario().setor());
        // Mas um slug que não existe não entra — e não há endpoint que liste as contas.
        assertFalse(auth.login("gerente-geral", "imperial123").isPresent());
        assertFalse(auth.login("cargo-que-nao-existe", "imperial123").isPresent());
    }

    @Test
    void senhaDaEquipeGuardadaSoComoHashBCrypt() {
        Conta camareira = auth.contaDe("camareira@imperialpalace.com").orElseThrow();
        assertNotEquals("imperial123", camareira.getSenhaHash(),
                "a senha nunca pode ficar em texto claro no banco");
        assertTrue(camareira.getSenhaHash().startsWith("$2a$") || camareira.getSenhaHash().startsWith("$2b$"),
                "o hash deve ser BCrypt: " + camareira.getSenhaHash());
        // E o login continua funcionando com a senha de demonstração.
        assertTrue(auth.login("camareira@imperialpalace.com", "imperial123").isPresent());
    }

    @Test
    void cadastroDeClienteCriaContaEEntraComVisaoDeHospede() {
        HotelService hotel = hotelComReservaPaga();

        AuthService.Sessao sessao = auth.cadastroCliente("Maria Silva", "maria@email.com", "senha123");
        assertEquals("Cliente", sessao.usuario().cargo());
        assertEquals("maria@email.com", sessao.usuario().usuario());

        // A conta nova já entra: mesmo e-mail e senha funcionam no login.
        assertTrue(auth.login("maria@email.com", "senha123").isPresent());
        assertFalse(auth.login("maria@email.com", "senha-errada").isPresent());

        // A conta está no banco (persiste) com hash BCrypt, não texto claro.
        Conta salva = auth.contaDe("maria@email.com").orElseThrow();
        assertEquals("GUEST", salva.getTipo());
        assertNotEquals("senha123", salva.getSenhaHash());
        assertTrue(salva.getSenhaHash().startsWith("$2a$") || salva.getSenhaHash().startsWith("$2b$"));

        // Cliente cadastrado vê só a visão de hóspede.
        Map<String, Object> painel = auth.meuPainel(sessao.usuario(), hotel);
        assertEquals("cliente", painel.get("tipo"));
        assertFalse(painel.containsKey("reservas"), "cliente não vê a lista de reservas da equipe");
        assertFalse(painel.containsKey("indicadores"), "cliente não vê indicadores");
    }

    @Test
    void cadastroDeClienteValidaDadosEDuplicado() {
        // Senha curta é recusada.
        try {
            auth.cadastroCliente("João", "joao@email.com", "123");
            assertFalse(true, "senha com menos de 6 caracteres deveria ser recusada");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("6 a 72 caracteres"));
        }
        // E-mail inválido é recusado.
        try {
            auth.cadastroCliente("João", "joao-sem-arroba", "senha123");
            assertFalse(true, "e-mail inválido deveria ser recusado");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("e-mail"));
        }
        // E-mail duplicado é recusado.
        auth.cadastroCliente("Ana", "ana@email.com", "senha123");
        try {
            auth.cadastroCliente("Ana Outra", "ana@email.com", "outra-senha");
            assertFalse(true, "e-mail duplicado deveria ser recusado");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Já existe"));
        }
        // E-mail da equipe: domínio reservado, recusado no cadastro.
        try {
            auth.cadastroCliente("Falsa Camareira", "camareira@imperialpalace.com", "senha123");
            assertFalse(true, "e-mail da equipe não pode ser recadastrado como cliente");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("reservado"));
        }
    }

    @Test
    void liderancaTemPainelAdminEOutrosCargosNao() {
        HotelService hotel = hotelComReservaPaga();

        Usuario gerenteGeral = auth.buscarConta("gerente.geral@imperialpalace.com").orElseThrow();
        Map<String, Object> painel = auth.meuPainel(gerenteGeral, hotel);
        assertTrue(painel.containsKey("admin"), "Gerente Geral deve ter o painel administrativo");
        assertEquals(true, painel.get("ehLideranca"));
        assertEquals(true, painel.get("podeGerenciarQuartos"));
        @SuppressWarnings("unchecked")
        Map<String, Object> admin = (Map<String, Object>) painel.get("admin");
        assertEquals("R$ 88.300,00", ((Map<String, Object>) admin.get("indicadores")).get("Lucro"));

        Usuario recepcionista = auth.buscarConta("recepcionista@imperialpalace.com").orElseThrow();
        Map<String, Object> painelRecepcao = auth.meuPainel(recepcionista, hotel);
        assertFalse(painelRecepcao.containsKey("admin"), "Recepcionista não tem painel administrativo");
        assertEquals(false, painelRecepcao.get("podeGerenciarQuartos"));

        Usuario governanta = auth.buscarConta("governanta@imperialpalace.com").orElseThrow();
        Map<String, Object> painelGovernanta = auth.meuPainel(governanta, hotel);
        assertTrue(painelGovernanta.containsKey("admin"), "Governanta é liderança e tem painel administrativo");
        assertEquals(false, painelGovernanta.get("podeGerenciarQuartos"),
                "Governanta não gerencia quartos");
    }
}
