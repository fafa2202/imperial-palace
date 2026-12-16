package com.imperialpalace.service;

import com.imperialpalace.TestClockConfig;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.model.Reserva;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Concorrência: dois cliques simultâneos não criam double booking nem
 * cobram duas vezes (trava global até o commit + @Version).
 * Sem @Transactional: cada thread usa a sua transação de verdade.
 */
@SpringBootTest
@Import(TestClockConfig.Fixo.class)
class ConcorrenciaTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 12);

    @Autowired private HotelService hotel;
    @Autowired private AuthService auth;
    @Autowired private com.imperialpalace.repository.ReservaRepository reservasRepo;

    @Test
    void criarReservaSimultaneaSoUmaVence() throws Exception {
        String email = "conc." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Concorrência", email, "senha123");
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch largada = new CountDownLatch(1);
        AtomicInteger sucessos = new AtomicInteger();
        AtomicInteger conflitos = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    largada.await();
                    hotel.criarReserva(305, "Concorrência", DIA.plusDays(20), DIA.plusDays(22),
                            email, null, 0, 2, false, false, false);
                    sucessos.incrementAndGet();
                } catch (IllegalStateException e) {
                    conflitos.incrementAndGet();
                } catch (Exception e) {
                    conflitos.incrementAndGet();
                }
            });
        }
        largada.countDown();
        pool.shutdown();
        pool.awaitTermination(60, TimeUnit.SECONDS);
        assertEquals(1, sucessos.get(), "só uma reserva vence a corrida");
        assertEquals(threads - 1, conflitos.get());
        // Limpeza: sem @Transactional, não poluir o banco das outras classes.
        hotel.minhasReservas(email).forEach(r -> reservasRepo.deleteById(r.getId()));
    }

    @Test
    void pagarSimultaneoNaoCobraDuasVezes() throws Exception {
        String email = "conc2." + UUID.randomUUID().toString().substring(0, 8) + "@exemplo.com";
        auth.cadastroCliente("Concorrência", email, "senha123");
        Reserva r = hotel.criarReserva(306, "Concorrência", DIA.plusDays(20), DIA.plusDays(22),
                email, null, 0, 2, false, false, false);
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch largada = new CountDownLatch(1);
        java.util.Set<String> chaves = java.util.concurrent.ConcurrentHashMap.newKeySet();
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    largada.await();
                    Reserva paga = hotel.pagarCartao(r.getId(), "4111111111111111", 1);
                    chaves.add(paga.getChaveDigital());
                } catch (Exception ignored) {
                    // Conflito otimista também é aceitável; o que não pode
                    // é gerar duas chaves/cobranças.
                }
            });
        }
        largada.countDown();
        pool.shutdown();
        pool.awaitTermination(60, TimeUnit.SECONDS);
        assertEquals(1, chaves.size(), "uma única chave gerada: " + chaves);
        Reserva fim = hotel.buscarReserva(r.getId()).orElseThrow();
        assertEquals(Reserva.Status.PAGA, fim.getStatus());
        assertEquals(chaves.iterator().next(), fim.getChaveDigital());
        reservasRepo.deleteById(r.getId());
    }
}
