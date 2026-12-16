package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Auditoria;
import com.imperialpalace.model.Quarto;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.AuditoriaRepository;
import com.imperialpalace.web.AcessoNegadoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Terceira revisão de qualidade (regras financeiras de cancelamento/no-show,
 * manutenção e overbooking, KPIs e auditoria), com o relógio fixo em
 * 12/11/2026 (07h em São Paulo):
 * 1) cancelamento 5 dias antes → multa R$ 0,00, quarto livre;
 * 2) cancelamento a menos de 48h → multa de 1 diária (ou o percentual
 *    configurado), com o líquido registrado;
 * 3) No-Show pela Recepção → quarto livre, multa e registro;
 * 4) manutenção bloqueia novas reservas e termina em "Aguardando Limpeza";
 * 5) sobreposição de datas (10–12 vs 11–13) → bloqueio com sugestão;
 * 6) KPIs por período com dados reais das reservas;
 * 7) auditoria registra tarifa, desconto e cancelamento com responsável.
 */
@SpringBootTest
@Transactional
@Import(TestClockConfig.Fixo.class)
class CancelamentoManutencaoTest {

    @Autowired
    private HotelService hotel;
    @Autowired
    private AuthService auth;
    @Autowired
    private AuditoriaRepository auditorias;
    @Autowired
    private com.imperialpalace.repository.ReservaRepository reservasRepo;

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    private String hospedeEmail;

    @BeforeEach
    void criarHospede() {
        hospedeEmail = "hospede." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Hóspede Teste", hospedeEmail, "senha123");
    }

    private Reserva criar(int quarto, LocalDate ci, LocalDate co) {
        return hotel.criarReserva(quarto, "Hóspede Teste", ci, co, hospedeEmail, null, 0, 2, false, false, false);
    }

    /** Cria/paga e volta as datas no banco (criar no passado é recusado). */
    private Reserva criarPassada(int quarto, LocalDate ci, LocalDate co) {
        long noites = java.time.temporal.ChronoUnit.DAYS.between(ci, co);
        Reserva r = pagar(criar(quarto, DIA, DIA.plusDays(noites)));
        r.setCheckin(ci);
        r.setCheckout(co);
        return reservasRepo.save(r);
    }

    private Reserva pagar(Reserva r) {
        return hotel.pagarCartao(r.getId(), "4111111111111111", 1);
    }

    // ---- história 1: cancelamento e no-show ----

    @Test
    void cancelamentoCincoDiasAntesSemMulta() {
        Reserva r = pagar(criar(402, DIA.plusDays(5), DIA.plusDays(7)));
        assertEquals(new BigDecimal("1716.00"), r.getValorPago());
        Reserva cancelada = hotel.cancelarReserva(r.getId(), hospedeEmail, "Cliente");
        assertEquals(Reserva.Status.CANCELADA, cancelada.getStatus());
        assertEquals(new BigDecimal("0.00"), cancelada.getMultaCancelamento());
        assertEquals(new BigDecimal("1716.00"), cancelada.getReembolsoRegistrado());
        assertTrue(cancelada.getCanceladoEm() != null, "o cancelamento registra quando aconteceu");
        assertTrue(hotel.disponibilidade(402, DIA.plusDays(5), DIA.plusDays(7)).disponivel(),
                "o quarto fica livre imediatamente");
    }

    @Test
    void cancelamentoMenosDe48hComMultaDeUmaDiaria() {
        // Check-in amanhã (13/11 às 14h, 31h de antecedência): dentro da janela de 48h.
        // Noites de sex/sáb a 1,2×: 936 + 936 = 1.872 + taxa 187,20 = 2.059,20 pagos.
        Reserva r = pagar(criar(402, DIA.plusDays(1), DIA.plusDays(3)));
        Reserva cancelada = hotel.cancelarReserva(r.getId(), hospedeEmail, "Cliente");
        assertEquals(Reserva.Status.CANCELADA, cancelada.getStatus());
        // Multa = 1ª noite real (sex 936) líquida + taxa 10% = 1.029,60.
        assertEquals(new BigDecimal("1029.60"), cancelada.getMultaCancelamento());
        assertEquals(new BigDecimal("1029.60"), cancelada.getReembolsoRegistrado(),
                "líquido = R$ 2.059,20 − R$ 1.029,60");
        assertTrue(cancelada.getMotivoBloqueio().contains("multa"),
                "o motivo registra a multa: " + cancelada.getMotivoBloqueio());
    }

    @Test
    void previsaoCancelamentoMostraMultaAntesDeConfirmar() {
        Reserva r = pagar(criar(402, DIA.plusDays(1), DIA.plusDays(3)));
        HotelService.PrevisaoCancelamento p = hotel.previsaoCancelamento(r.getId());
        assertFalse(p.gratuita());
        assertEquals(new BigDecimal("1029.60"), p.multa());
        assertEquals(new BigDecimal("1029.60"), p.valorLiquido());
        assertEquals(48, p.janelaHoras());
        assertEquals("DIARIA", p.modoMulta());
        // A reserva continua ativa — a prévia não cancela nada.
        assertEquals(Reserva.Status.PAGA, hotel.buscarReserva(r.getId()).orElseThrow().getStatus());
    }

    @Test
    void politicaPercentualTrocaAMulta() {
        // Janela de 48h: check-in amanhã às 14h está a 31h — dentro da
        // janela de penalidade, a multa vira 50% do pago.
        hotel.salvarPoliticaCancelamento("Gerente Geral", "gerente.geral@imperialpalace.com",
                48, "PERCENTUAL", new BigDecimal("50"));
        Reserva r = pagar(criar(402, DIA.plusDays(1), DIA.plusDays(3)));
        Reserva cancelada = hotel.cancelarReserva(r.getId(), hospedeEmail, "Cliente");
        assertEquals(new BigDecimal("1029.60"), cancelada.getMultaCancelamento(),
                "50% de R$ 2.059,20 = R$ 1.029,60");
        assertEquals(new BigDecimal("1029.60"), cancelada.getReembolsoRegistrado());
    }

    @Test
    void politicaSoGerenteGeralMuda() {
        assertThrows(AcessoNegadoException.class, () ->
                hotel.salvarPoliticaCancelamento("Recepcionista", "recepcionista@imperialpalace.com",
                        24, "DIARIA", null));
        assertThrows(IllegalArgumentException.class, () ->
                hotel.salvarPoliticaCancelamento("Gerente Geral", "gerente.geral@imperialpalace.com",
                        48, "PERCENTUAL", new BigDecimal("150")));
    }

    @Test
    void noShowLiberaQuartoEAplicaMulta() {
        // Estadia 10–12/11 (check-in já passou, sem check-in feito).
        Reserva r = criarPassada(404, DIA.minusDays(2), DIA);
        assertEquals(new BigDecimal("3025.00"), r.getValorPago());
        Reserva noShow = hotel.marcarNoShow(r.getId(), "Recepcionista", "Recepção e Reservas",
                "recepcionista@imperialpalace.com");
        assertEquals(Reserva.Status.NO_SHOW, noShow.getStatus());
        // 1ª noite 1.250 + taxa 10% = 1.375 de multa; líquido 3.025 − 1.375.
        assertEquals(new BigDecimal("1375.00"), noShow.getMultaCancelamento());
        assertEquals(new BigDecimal("1650.00"), noShow.getReembolsoRegistrado());
        assertTrue(noShow.getNoShowEm() != null);
        assertTrue(noShow.getNoShowPor().contains("recepcionista@imperialpalace.com"));
        assertTrue(hotel.disponibilidade(404, DIA, DIA.plusDays(2)).disponivel(),
                "o quarto fica livre para nova locação");
        assertEquals(0, noShow.getPontosCreditadosBase(), "No-Show não credita pontos");
    }

    @Test
    void noShowSoRecepcaoEMarcacaoInvalida() {
        Reserva r = criarPassada(404, DIA.minusDays(2), DIA);
        assertThrows(AcessoNegadoException.class, () ->
                hotel.marcarNoShow(r.getId(), "Governanta", "Governança", "governanta@imperialpalace.com"));
        Reserva futura = pagar(criar(405, DIA.plusDays(5), DIA.plusDays(7)));
        assertThrows(IllegalStateException.class, () ->
                hotel.marcarNoShow(futura.getId(), "Recepcionista", "Recepção e Reservas",
                        "recepcionista@imperialpalace.com"));
    }

    // ---- história 2: manutenção e sobreposição ----

    @Test
    void manutencaoBloqueiaReservaEVaiParaLimpeza() {
        Map<String, Object> inicio = hotel.iniciarManutencao(403, "Governanta", "Governança",
                "governanta@imperialpalace.com", "Ar-condicionado quebrado");
        assertEquals(true, inicio.get("emManutencao"));
        assertTrue(hotel.listarManutencoes().stream().anyMatch(m -> (int) m.get("quarto") == 403));
        // Some das buscas de quartos livres.
        assertTrue(hotel.quartosLivres(DIA, DIA.plusDays(2)).stream()
                .noneMatch(q -> (int) q.get("numero") == 403), "quarto em manutenção não aparece como livre");
        assertFalse(hotel.disponibilidade(403, DIA, DIA.plusDays(2)).disponivel());
        // Reserva direta bloqueada com mensagem de manutenção.
        IllegalStateException erro = assertThrows(IllegalStateException.class,
                () -> criar(403, DIA.plusDays(3), DIA.plusDays(5)));
        assertTrue(erro.getMessage().contains("manutenção"), "mensagem fala de manutenção: " + erro.getMessage());
        // Encerrar NÃO volta direto para "Disponível": vai para "Aguardando Limpeza".
        Map<String, Object> fim = hotel.encerrarManutencao(403, "Recepcionista", "Recepção e Reservas",
                "recepcionista@imperialpalace.com");
        assertEquals(false, fim.get("emManutencao"));
        assertEquals(true, fim.get("emLimpeza"));
        assertTrue(hotel.quarto(403).orElseThrow().isEmLimpeza());
        // Só depois da limpeza concluída o quarto volta à venda.
        hotel.concluirLimpeza(403, "Governanta", "governanta@imperialpalace.com");
        assertFalse(hotel.quarto(403).orElseThrow().isEmLimpeza());
        assertTrue(hotel.disponibilidade(403, DIA, DIA.plusDays(2)).disponivel());
    }

    @Test
    void manutencaoSoGovernancaOuRecepcao() {
        assertThrows(AcessoNegadoException.class, () ->
                hotel.iniciarManutencao(403, "Concierge", "Recepção e Reservas",
                        "concierge@imperialpalace.com", "teste"));
        assertThrows(IllegalStateException.class, () ->
                hotel.encerrarManutencao(403, "Governanta", "Governança", "governanta@imperialpalace.com"));
    }

    @Test
    void sobreposicaoDeDatasBloqueiaComSugestao() {
        criar(402, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));
        // 11–13/12 sobrepõe parcialmente a reserva de 10–12/12.
        HotelService.QuartoOcupadoException erro = assertThrows(
                HotelService.QuartoOcupadoException.class,
                () -> criar(402, LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 13)));
        assertTrue(erro.getAlternativo() > 0, "o bloqueio sugere outro quarto");
        // 12–14/12 NÃO sobrepõe (o check-out do dia 12 libera o quarto no dia 12).
        Reserva seguinte = criar(402, LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 14));
        assertEquals(Reserva.Status.TRAVADA, seguinte.getStatus());
    }

    // ---- história 3: KPIs e auditoria ----

    @Test
    void kpisPorPeriodoComDadosReais() {
        // A: 402 entra hoje, 2 noites (qui 780 + sex 936) → R$ 1.887,60.
        // B: 403 (Suíte Família, R$ 950), 06–13/11, 7 noites (sex/sáb a
        // 1,2×: 1.140 + 1.140 + 950 × 5 = 7.030) → R$ 7.733,00.
        pagar(criar(402, DIA, DIA.plusDays(2)));
        criarPassada(403, DIA.minusDays(6), DIA.plusDays(1));
        Map<String, Object> hoje = hotel.kpis("hoje");
        assertEquals(3, hoje.get("taxaOcupacao"), "2 diárias ocupadas de 77 vendáveis = 3%");
        assertEquals(2, hoje.get("diariasOcupadas"));
        assertEquals(77, hoje.get("diariasPossiveis"));
        assertEquals(1, hoje.get("reservasAtivas"), "só a reserva A tem check-in hoje");
        assertEquals(new BigDecimal("1887.60"), hoje.get("receita"));
        Map<String, Object> semana = hotel.kpis("7dias");
        assertEquals(1, semana.get("taxaOcupacao"), "8 de 539 diárias possíveis = 1,48% → 1%");
        assertEquals(8, semana.get("diariasOcupadas"));
        assertEquals(539, semana.get("diariasPossiveis"));
        assertEquals(2, semana.get("reservasAtivas"));
        assertEquals(new BigDecimal("9620.60"), semana.get("receita"));
        Map<String, Object> mes = hotel.kpis("mes");
        assertEquals(1, mes.get("taxaOcupacao"), "8 de 924 diárias possíveis = 0,87% → 1%");
        assertEquals(8, mes.get("diariasOcupadas"));
        assertEquals(924, mes.get("diariasPossiveis"));
        assertEquals(2, mes.get("reservasAtivas"));
        assertEquals(new BigDecimal("9620.60"), mes.get("receita"));
    }

    @Test
    void kpisContamCancelamentoEMulta() {
        Reserva r = pagar(criar(402, DIA.plusDays(1), DIA.plusDays(3)));
        hotel.cancelarReserva(r.getId(), hospedeEmail, "Cliente");
        Map<String, Object> hoje = hotel.kpis("hoje");
        assertEquals(1, hoje.get("reservasCanceladas"), "o cancelamento de hoje conta no período");
        assertEquals(new BigDecimal("1029.60"), hoje.get("multas"));
        assertEquals(new BigDecimal("1029.60"), hoje.get("reembolsos"));
        assertEquals(new BigDecimal("0.00"), hoje.get("receita"), "reserva cancelada não é receita");
    }

    @Test
    void auditoriaRegistraAlteracoesCriticas() {
        Quarto dados = new Quarto();
        dados.setDiaria(new BigDecimal("800.00"));
        hotel.atualizarQuarto("Gerente Geral", "gerente.geral@imperialpalace.com", 402, dados);
        hotel.aplicarDesconto("Gerente Geral", "gerente.geral@imperialpalace.com", 402, 10);
        Reserva r = pagar(criar(405, DIA.plusDays(5), DIA.plusDays(7)));
        hotel.cancelarReserva(r.getId(), hospedeEmail, "Cliente");
        List<Auditoria> log = auditorias.findAllByOrderByQuandoDesc();
        assertTrue(log.stream().anyMatch(a -> "MUDANCA_TARIFA".equals(a.getAcao())
                        && "quarto:402".equals(a.getEntidade())
                        && a.getValorAnterior().contains("780")
                        && a.getValorNovo().contains("800")
                        && "gerente.geral@imperialpalace.com".equals(a.getUsuario())),
                "a mudança de tarifa está no log com responsável e valores");
        assertTrue(log.stream().anyMatch(a -> "DESCONTO".equals(a.getAcao())
                        && "quarto:402".equals(a.getEntidade())
                        && "10%".equals(a.getValorNovo())));
        assertTrue(log.stream().anyMatch(a -> "CANCELAMENTO".equals(a.getAcao())
                        && ("reserva:" + r.getId()).equals(a.getEntidade())
                        && a.getValorNovo().contains("CANCELADA")));
    }
}
