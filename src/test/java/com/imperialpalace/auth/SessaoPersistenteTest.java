package com.imperialpalace.auth;

import com.imperialpalace.config.BancoExternoConfig;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.CartaoSalvoRepository;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.ConversaChatRepository;
import com.imperialpalace.repository.MensagemChatRepository;
import com.imperialpalace.repository.NotificacaoLeituraRepository;
import com.imperialpalace.repository.NotificacaoRepository;
import com.imperialpalace.repository.ReservaRepository;
import com.imperialpalace.repository.SessaoContaRepository;
import com.imperialpalace.repository.StoryChatRepository;
import com.imperialpalace.service.HotelService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.imperialpalace.TestClockConfig;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * §69 — login e reserva não somem quando a hospedagem reinicia/dorme.
 * O "reinício" é simulado com uma instância NOVA do AuthService (memória
 * zerada, mesmo banco): antes o token morria junto; agora a sessão está
 * persistida e o login volta, com a reserva paga visível.
 */
@SpringBootTest
@Import(TestClockConfig.Fixo.class)
class SessaoPersistenteTest {

    @Autowired private AuthService auth;
    @Autowired private HotelService hotel;
    @Autowired private ContaRepository contas;
    @Autowired private ReservaRepository reservas;
    @Autowired private CartaoSalvoRepository cartoes;
    @Autowired private NotificacaoRepository notificacoes;
    @Autowired private NotificacaoLeituraRepository notificacaoLeituras;
    @Autowired private ConversaChatRepository conversasChat;
    @Autowired private MensagemChatRepository mensagensChat;
    @Autowired private StoryChatRepository storiesChat;
    @Autowired private SessaoContaRepository sessoesPersistidas;
    @Autowired private PasswordEncoder senhas;

    private final java.util.List<String> reservasCriadas = new java.util.ArrayList<>();
    private final java.util.List<String> emailsCriados = new java.util.ArrayList<>();

    /** Banco de teste é compartilhado: não deixar reserva/conta p/ os outros. */
    @AfterEach
    void limpar() {
        reservasCriadas.forEach(id -> reservas.findById(id).ifPresent(reservas::delete));
        emailsCriados.forEach(email -> {
            sessoesPersistidas.deleteByContaEmail(email);
            contas.findById(email).ifPresent(contas::delete);
        });
    }

    /** Instância nova = processo reiniciado (memória vazia, banco igual). */
    private AuthService aposReinicio() {
        AuthService novo = new AuthService(contas, reservas, cartoes, notificacoes,
                notificacaoLeituras, conversasChat, mensagensChat, storiesChat, senhas);
        novo.setSessoesPersistidas(sessoesPersistidas);
        return novo;
    }

    @Test
    void loginEReservaPagaSobrevivemAoReinicio() {
        String email = "persistencia." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        AuthService.Sessao sessao = auth.cadastroCliente("Hóspede Persistência", email, "senha123");
        emailsCriados.add(email);

        Reserva reserva = hotel.criarReserva(208, "Hóspede Persistência",
                LocalDate.of(2027, 3, 10), LocalDate.of(2027, 3, 12),
                email, null, 0, 2, false, false, false);
        reservasCriadas.add(reserva.getId());
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        assertEquals(Reserva.Status.PAGA, reservas.findById(reserva.getId()).orElseThrow().getStatus());

        // Reinício da hospedagem: memória zera, banco fica.
        AuthService depois = aposReinicio();
        assertTrue(depois.validarToken(sessao.token()).isPresent(),
                "token continua válido depois do reinício");
        assertEquals(email, depois.validarToken(sessao.token()).orElseThrow().usuario());

        // Relogar com e-mail/senha também funciona e a reserva paga está lá.
        assertTrue(depois.login(email, "senha123").isPresent());
        Reserva relida = reservas.findById(reserva.getId()).orElseThrow();
        assertEquals(Reserva.Status.PAGA, relida.getStatus());
        assertEquals(email, relida.getContaEmail());

        // Expiração automática nunca cancela reserva paga, mesmo muito depois.
        hotel.verificarExpiracoes(Instant.now().plusSeconds(60L * 60 * 24 * 7));
        assertEquals(Reserva.Status.PAGA, reservas.findById(reserva.getId()).orElseThrow().getStatus());
    }

    @Test
    void logoutRevogaSessaoPersistida() {
        String email = "logout." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        AuthService.Sessao sessao = auth.cadastroCliente("Hóspede Logout", email, "senha123");
        emailsCriados.add(email);
        auth.logout(sessao.token());
        assertFalse(aposReinicio().validarToken(sessao.token()).isPresent());
    }

    @Test
    void botaoDemoVoltaParaAMesmaContaComAReserva() {
        AuthService.Sessao primeira = auth.loginHospedeDemo();
        Reserva reserva = hotel.criarReserva(209, "Hóspede de demonstração",
                LocalDate.of(2027, 4, 10), LocalDate.of(2027, 4, 12),
                primeira.usuario().usuario(), null, 0, 2, false, false, false);
        reservasCriadas.add(reserva.getId());
        emailsCriados.add(primeira.usuario().usuario());
        hotel.pagarCartao(reserva.getId(), "4111111111111111", 1);
        auth.logout(primeira.token());

        // Sair e clicar de novo: mesma conta, reserva paga continua dela.
        AuthService.Sessao segunda = aposReinicio().loginHospedeDemo();
        assertEquals(primeira.usuario().usuario(), segunda.usuario().usuario());
        Reserva relida = reservas.findById(reserva.getId()).orElseThrow();
        assertEquals(Reserva.Status.PAGA, relida.getStatus());
        assertEquals(segunda.usuario().usuario(), relida.getContaEmail());
        assertEquals(null, relida.getTravaExpiraEm(), "paga sem relógio de trava");
        assertEquals(null, relida.getPixExpiraEm(), "paga sem relógio de PIX");
    }

    @Test
    void databaseUrlPostgresViraJdbc() {
        Map<String, Object> props = BancoExternoConfig.traduzir(
                "postgres://usuario:senha%40x@dpg-exemplo-a:5432/imperial");
        assertEquals("jdbc:postgresql://dpg-exemplo-a:5432/imperial?sslmode=prefer",
                props.get("spring.datasource.url"));
        assertEquals("usuario", props.get("spring.datasource.username"));
        assertEquals("senha@x", props.get("spring.datasource.password"));
        assertTrue(BancoExternoConfig.traduzir("https://exemplo.com").isEmpty());
    }
}
