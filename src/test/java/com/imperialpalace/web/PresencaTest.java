package com.imperialpalace.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;

import com.imperialpalace.service.PresencaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Presença em tempo real: heartbeat conta sessões de verdade, por
 * quarto; sessão sem heartbeat há mais de 90 s some da contagem.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PresencaTest {

    @Autowired
    private MockMvc mock;

    /** Relógio de teste com o tempo na mão (para provar a expiração). */
    static final class RelogioMutavel extends Clock {
        private Instant agora;

        RelogioMutavel(Instant inicio) {
            this.agora = inicio;
        }

        void avancar(Duration d) {
            agora = agora.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("America/Sao_Paulo");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    @Test
    void contaSessoesESeparaPorQuarto() {
        PresencaService p = new PresencaService(new RelogioMutavel(Instant.parse("2026-12-03T10:00:00Z")));
        p.heartbeat("sessao-a", 402);
        p.heartbeat("sessao-b", 402);
        p.heartbeat("sessao-c", 405);
        p.heartbeat("sessao-d", null);
        Map<String, Object> r = p.online();
        assertEquals(4, r.get("online"));
        @SuppressWarnings("unchecked")
        Map<String, Integer> porQuarto = (Map<String, Integer>) r.get("porQuarto");
        assertEquals(2, porQuarto.get("402"));
        assertEquals(1, porQuarto.get("405"));
        assertTrue(!porQuarto.containsKey("403"));
    }

    @Test
    void trocarDeQuartoMoveASessao() {
        PresencaService p = new PresencaService(new RelogioMutavel(Instant.parse("2026-12-03T10:00:00Z")));
        p.heartbeat("sessao-a", 402);
        p.heartbeat("sessao-a", 405);
        @SuppressWarnings("unchecked")
        Map<String, Integer> porQuarto = (Map<String, Integer>) p.online().get("porQuarto");
        assertEquals(1, p.online().get("online"));
        assertEquals(1, porQuarto.get("405"));
        assertTrue(!porQuarto.containsKey("402"));
    }

    @Test
    void sessaoSemHeartbeatSomeDepoisDe90s() {
        RelogioMutavel relogio = new RelogioMutavel(Instant.parse("2026-12-03T10:00:00Z"));
        PresencaService p = new PresencaService(relogio);
        p.heartbeat("sessao-a", 402);
        p.heartbeat("sessao-b", 402);
        relogio.avancar(Duration.ofSeconds(89));
        p.heartbeat("sessao-a", 402); // só a A renova
        relogio.avancar(Duration.ofSeconds(2)); // B está há 91 s sem heartbeat
        Map<String, Object> r = p.online();
        assertEquals(1, r.get("online"));
        @SuppressWarnings("unchecked")
        Map<String, Integer> porQuarto = (Map<String, Integer>) r.get("porQuarto");
        assertEquals(1, porQuarto.get("402"));
    }

    @Test
    void heartbeatInvalidoRejeitado() {
        PresencaService p = new PresencaService(new RelogioMutavel(Instant.parse("2026-12-03T10:00:00Z")));
        assertThrows(IllegalArgumentException.class, () -> p.heartbeat(null, 402));
        assertThrows(IllegalArgumentException.class, () -> p.heartbeat("   ", 402));
        assertThrows(IllegalArgumentException.class, () -> p.heartbeat("sessao-a", 42));
    }

    @Test
    void endpointsContamDuasSessoesNo402() throws Exception {
        String s1 = "teste-http-1-" + System.nanoTime();
        String s2 = "teste-http-2-" + System.nanoTime();
        mock.perform(post("/api/presenca/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessaoId\":\"" + s1 + "\",\"quarto\":402}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.online").value(1))
                .andExpect(jsonPath("$.porQuarto['402']").value(1));
        mock.perform(post("/api/presenca/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessaoId\":\"" + s2 + "\",\"quarto\":402}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.online").value(2))
                .andExpect(jsonPath("$.porQuarto['402']").value(2));
        mock.perform(get("/api/presenca/online"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.online").value(2))
                .andExpect(jsonPath("$.porQuarto['402']").value(2));
    }

    @Test
    void heartbeatSemSessaoIdDa400() throws Exception {
        mock.perform(post("/api/presenca/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessaoId\":\"\",\"quarto\":402}"))
                .andExpect(status().isBadRequest());
    }
}
