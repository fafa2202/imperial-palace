package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.auth.Usuario;
import com.imperialpalace.model.Quarto;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.QuartoRepository;
import com.imperialpalace.repository.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Inventário oficial (79 quartos, 77 vendáveis), perfis novos
 * (proprietário Roger Kecler, administrador, financeiro) e regras da
 * casa (check-in 14h, check-out 12h + 10 min, mínimo 1 diária,
 * cancelamento gratuito até 48h antes das 14h do check-in).
 * Relógio fixo: 12/11/2026, 07h em São Paulo.
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class InventarioPerfisRegrasTest {

    @Autowired
    private HotelService hotel;
    @Autowired
    private AuthService auth;
    @Autowired
    private QuartoRepository quartosRepo;
    @Autowired
    private ReservaRepository reservasRepo;

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    private String hospedeEmail;

    @BeforeEach
    void criarHospede() {
        hospedeEmail = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Hóspede Teste", hospedeEmail, "senha123");
    }

    private Reserva criarPaga(int quarto, LocalDate ci, LocalDate co) {
        Reserva r = hotel.criarReserva(quarto, "Hóspede Teste", ci, co,
                hospedeEmail, null, 0, 2, false, false, false);
        return hotel.pagarCartao(r.getId(), "4111111111111111", 1);
    }

    // ---- inventário: 79 quartos, 77 vendáveis, 5 categorias ----

    @Test
    void inventarioTem79Quartos77VendaveisEm8Andares() {
        List<Quarto> quartos = hotel.listarQuartos();
        assertEquals(79, quartos.size(), "79 quartos no total");
        assertEquals(77, quartos.stream().filter(Quarto::isVendavel).count(),
                "77 vendáveis");
        Map<Integer, Long> porAndar = quartos.stream()
                .collect(Collectors.groupingBy(q -> q.getNumero() / 100, Collectors.counting()));
        assertEquals(Map.of(1, 11L, 2, 11L, 3, 8L, 4, 8L, 5, 8L, 6, 12L, 7, 12L, 8, 9L),
                porAndar, "distribuição por andar (1º ao 8º)");
        Map<String, Long> porCategoria = quartos.stream().filter(Quarto::isVendavel)
                .collect(Collectors.groupingBy(Quarto::getTipo, Collectors.counting()));
        assertEquals(Map.of("Standard", 15L, "Deluxe", 15L, "Suíte Executiva", 19L,
                        "Família", 13L, "Suíte Master", 15L),
                porCategoria, "só as 5 categorias oficiais entre os vendáveis");
    }

    @Test
    void quartos402_405_508ExistemComMesmoPrecoDeAntes() {
        for (int numero : new int[]{402, 405, 508}) {
            Quarto q = hotel.quarto(numero).orElseThrow();
            assertTrue(q.isVendavel(), numero + " continua vendável");
            assertEquals("Suíte Executiva", q.getTipo(), numero + " (antes Vista Piscina)");
            assertEquals(new BigDecimal("780.00"), q.getDiaria(),
                    numero + " mantém a diária de R$ 780 já apresentada");
            assertEquals(3, q.getCapacidade(), numero + " mantém a capacidade");
        }
        // E continua reservável pelo mesmo preço.
        Reserva r = criarPaga(402, DIA.plusDays(10), DIA.plusDays(11));
        assertEquals(Reserva.Status.PAGA, r.getStatus());
    }

    @Test
    void diariasPorCategoria() {
        Map<String, BigDecimal> esperado = Map.of(
                "Standard", new BigDecimal("350.00"),
                "Deluxe", new BigDecimal("500.00"),
                "Suíte Executiva", new BigDecimal("780.00"),
                "Família", new BigDecimal("950.00"),
                "Suíte Master", new BigDecimal("1250.00"));
        for (Quarto q : hotel.listarQuartos()) {
            if (q.isVendavel()) {
                assertEquals(esperado.get(q.getTipo()), q.getDiaria(),
                        "diária do " + q.getNumero() + " (" + q.getTipo() + ")");
            }
        }
    }

    @Test
    void quartosDeApoio101e102NaoSaoVendaveisNemReservaveis() {
        for (int numero : new int[]{101, 102}) {
            Quarto q = hotel.quarto(numero).orElseThrow();
            assertFalse(q.isVendavel(), numero + " é de apoio, fora da venda");
            assertTrue(q.isEmManutencao(), numero + " marcado em manutenção/apoio");
            assertTrue(q.getManutencaoMotivo() != null
                    && q.getManutencaoMotivo().contains("apoio"),
                    numero + " com motivo claro: " + q.getManutencaoMotivo());
            assertFalse(hotel.disponibilidade(numero, DIA.plusDays(3), DIA.plusDays(4)).disponivel(),
                    numero + " nunca aparece disponível");
            assertThrows(IllegalStateException.class, () -> hotel.criarReserva(numero,
                    "Hóspede Teste", DIA.plusDays(3), DIA.plusDays(4),
                    hospedeEmail, null, 0, 1, false, false, false));
        }
        // Apoio não entra nos livres nem no mapa como disponível.
        assertTrue(hotel.quartosLivres(DIA.plusDays(3), DIA.plusDays(4)).stream()
                .noneMatch(m -> (int) m.get("numero") == 101 || (int) m.get("numero") == 102));
        assertTrue(hotel.mapaQuartos().stream()
                .filter(m -> (int) m.get("numero") <= 102)
                .noneMatch(m -> Boolean.TRUE.equals(m.get("disponivel"))));
    }

    @Test
    void migracaoDeBancoAntigoGanhaQuartosSemApagarReservas() {
        // Reserva real no 402 antes da "migração".
        Reserva reserva = criarPaga(402, DIA.plusDays(10), DIA.plusDays(12));
        // Simula o banco antigo: só os 24 quartos históricos, com os tipos
        // antigos e sem o campo vendavel.
        List<Quarto> todos = quartosRepo.findAll();
        for (Quarto q : todos) {
            int andar = q.getNumero() / 100;
            int fim = q.getNumero() % 100;
            boolean historico = andar >= 3 && andar <= 5 && fim >= 1 && fim <= 8;
            if (!historico) {
                quartosRepo.delete(q);
            } else {
                q.setVendavel(null);
                quartosRepo.save(q);
            }
        }
        Quarto q402 = quartosRepo.findById(402).orElseThrow();
        q402.setTipo("Suíte Vista Piscina");
        q402.setNome("Suíte Vista Piscina");
        quartosRepo.save(q402);
        assertEquals(24, quartosRepo.count(), "banco antigo simulado: 24 quartos");

        hotel.garantirInventario();

        assertEquals(79, quartosRepo.count(), "migração completa o inventário");
        Quarto migrado = quartosRepo.findById(402).orElseThrow();
        assertEquals("Suíte Executiva", migrado.getTipo(), "tipo mapeado p/ nova categoria");
        assertEquals(new BigDecimal("780.00"), migrado.getDiaria(), "diária do 402 intacta");
        assertEquals(3, migrado.getCapacidade(), "capacidade do 402 intacta");
        Reserva intacta = reservasRepo.findById(reserva.getId()).orElseThrow();
        assertEquals(Reserva.Status.PAGA, intacta.getStatus(), "reserva não foi apagada");
        assertEquals(402, intacta.getQuartoNumero());

        // Idempotente: rodar de novo não duplica nem muda nada.
        hotel.garantirInventario();
        assertEquals(79, quartosRepo.count());
        assertEquals(new BigDecimal("780.00"),
                quartosRepo.findById(402).orElseThrow().getDiaria());
    }

    // ---- perfis / login / RBAC ----

    @Test
    void proprietarioEhRogerKeclerEEntraComSenhaDemo() {
        Usuario u = auth.buscarConta("proprietario@imperialpalace.com").orElseThrow();
        assertEquals("Roger Kecler", u.nome());
        assertEquals("Proprietário", u.cargo());
        assertTrue(auth.login("proprietario", "imperial123").isPresent(),
                "slug do proprietário continua entrando");
        assertTrue(AuthService.podeVerFinanceiro(u.cargo()));
        assertTrue(AuthService.podeVerGerencial(u.cargo()));
    }

    @Test
    void administradorEFinanceiroTemLoginProprioERbac() {
        Usuario admin = auth.buscarConta("administrador@imperialpalace.com").orElseThrow();
        assertEquals("Administrador", admin.cargo());
        assertTrue(auth.login("administrador", "imperial123").isPresent());
        assertTrue(AuthService.ehLideranca(admin.cargo()));
        assertTrue(AuthService.podeVerFinanceiro(admin.cargo()));
        assertTrue(AuthService.podeVerGerencial(admin.cargo()));
        assertTrue(AuthService.podeGerenciarQuartos(admin.cargo()));
        assertTrue(AuthService.podeGerenciarManutencao(admin.cargo(), admin.setor()));
        assertTrue(AuthService.podeMarcarNoShow(admin.cargo(), admin.setor()));
        // Painel da direção com indicadores.
        Map<String, Object> painelAdmin = auth.meuPainel(admin, hotel);
        assertEquals("direcao", painelAdmin.get("tipo"));
        assertTrue(painelAdmin.containsKey("indicadores"));

        Usuario fin = auth.buscarConta("financeiro@imperialpalace.com").orElseThrow();
        assertEquals("Financeiro", fin.cargo());
        assertTrue(auth.login("financeiro", "imperial123").isPresent());
        assertTrue(AuthService.podeVerFinanceiro(fin.cargo()));
        assertFalse(AuthService.ehLideranca(fin.cargo()),
                "financeiro operacional não é liderança");
        Map<String, Object> painelFin = auth.meuPainel(fin, hotel);
        assertEquals("financeiro", painelFin.get("tipo"));
        assertTrue(painelFin.containsKey("caixa"));
    }

    @Test
    void governancaNaoVeValoresEMensageiroRhContinuam() {
        // Governança (governanta/camareira): painel só de limpeza, sem valores.
        for (String email : new String[]{"governanta@imperialpalace.com",
                "camareira@imperialpalace.com"}) {
            Usuario u = auth.buscarConta(email).orElseThrow();
            assertFalse(AuthService.podeVerFinanceiro(u.cargo()),
                    u.cargo() + " não vê financeiro");
            Map<String, Object> painel = auth.meuPainel(u, hotel);
            assertEquals("governanca", painel.get("tipo"));
            assertFalse(painel.containsKey("indicadores"));
            assertFalse(painel.containsKey("caixa"));
            assertFalse(painel.containsKey("reservas"),
                    "governança não recebe reservas com valores");
        }
        // Perfis pedidos que já existiam continuam com login próprio.
        assertTrue(auth.login("mensageiro", "imperial123").isPresent());
        assertTrue(auth.login("rh", "imperial123").isPresent());
        assertTrue(auth.login("recepcionista", "imperial123").isPresent());
        assertTrue(auth.login("gerente.geral", "imperial123").isPresent());
        assertTrue(auth.login("tecnico.manutencao", "imperial123").isPresent());
    }

    // ---- regras da casa ----

    @Test
    void horariosOficiaisEMinimoDeUmaDiaria() {
        assertEquals(LocalTime.of(14, 0), HotelService.HORA_CHECKIN);
        assertEquals(LocalTime.of(12, 0), HotelService.HORA_CHECKOUT);
        assertEquals(10, HotelService.TOLERANCIA_CHECKOUT.toMinutes());
        assertEquals(1, HotelService.MIN_NOITES);
        // Mesmo dia (0 diárias) é recusado; 1 diária passa.
        assertThrows(IllegalArgumentException.class, () -> hotel.criarReserva(402,
                "Hóspede Teste", DIA.plusDays(3), DIA.plusDays(3),
                hospedeEmail, null, 0, 2, false, false, false));
        Reserva umaNoite = hotel.criarReserva(402, "Hóspede Teste",
                DIA.plusDays(3), DIA.plusDays(4), hospedeEmail, null, 0, 2, false, false, false);
        assertEquals(1, umaNoite.diarias());
        hotel.cancelarReserva(umaNoite.getId());
    }

    @Test
    void cancelamentoMaisDe48hAntesDas14hSemMulta() {
        // Check-in seg 16/11/2026 às 14h. Cancelar 50h antes (sáb 14/11
        // ao meio-dia) é GRATUITO — regressão: contando até a meia-noite
        // seriam 36h e cobrava multa indevida.
        Reserva r = criarPaga(402, DIA.plusDays(4), DIA.plusDays(6));
        Instant cinquentaHorasAntes = Instant.parse("2026-11-14T15:00:00Z"); // 12h SP
        HotelService.PrevisaoCancelamento p = hotel.calcularMulta(r, cinquentaHorasAntes);
        assertEquals(50, p.horasAteCheckin());
        assertTrue(p.gratuita(), "50h antes das 14h = dentro da janela gratuita");
        assertEquals(new BigDecimal("0.00"), p.multa());
        assertEquals(p.totalPago(), p.valorLiquido(), "reembolso total");

        // Fronteira exata: 48h antes das 14h (sáb 14/11 às 14h) também é grátis.
        Instant quarentaEOito = Instant.parse("2026-11-14T17:00:00Z"); // 14h SP
        HotelService.PrevisaoCancelamento fronteira = hotel.calcularMulta(r, quarentaEOito);
        assertEquals(48, fronteira.horasAteCheckin());
        assertTrue(fronteira.gratuita());
        assertEquals(new BigDecimal("0.00"), fronteira.multa());
    }

    @Test
    void cancelamentoMenosDe48hComMultaDeUmaDiaria() {
        // Mesmo check-in (seg 16/11 às 14h): 1 min depois da fronteira
        // (47h59) já cobra multa de 1 diária.
        Reserva r = criarPaga(402, DIA.plusDays(4), DIA.plusDays(6));
        Instant depoisDaFronteira = Instant.parse("2026-11-14T17:01:00Z"); // 14h01 SP
        HotelService.PrevisaoCancelamento p = hotel.calcularMulta(r, depoisDaFronteira);
        assertFalse(p.gratuita());
        // 1 diária: seg 780 + taxa 10% = 858,00 (noites seg/ter sem fim de semana).
        assertEquals(new BigDecimal("858.00"), p.multa());
        assertEquals(new BigDecimal("858.00"), p.valorLiquido(),
                "líquido = 1.716,00 pagos − 858,00 de multa");

        // E o cancelamento de verdade dentro de 48h aplica a mesma multa:
        // check-in amanhã (13/11), agora 12/11 07h = 31h até as 14h.
        Reserva amanha = criarPaga(405, DIA.plusDays(1), DIA.plusDays(2));
        Reserva cancelada = hotel.cancelarReserva(amanha.getId(), hospedeEmail, "Cliente");
        assertTrue(cancelada.getMultaCancelamento().signum() > 0,
                "dentro de 48h a multa é cobrada");
    }

    @Test
    void politicaPadraoEh48hMultaUmaDiaria() {
        assertEquals(48, hotel.politicaCancelamento().getJanelaGratuitaHoras());
        assertEquals("DIARIA", hotel.politicaCancelamento().getModoMulta());
    }
}
