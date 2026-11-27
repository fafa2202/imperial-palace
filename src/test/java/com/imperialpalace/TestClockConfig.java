package com.imperialpalace;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Relógio fixo para os testes (12/11/2026, 07h em São Paulo = 10h UTC):
 * as regras de expiração, chave às 11h e pontos ficam determinísticas.
 */
public class TestClockConfig {

    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    public static final Instant AGORA = Instant.parse("2026-11-12T10:00:00Z");

    @TestConfiguration
    public static class Fixo {
        @Bean
        @Primary
        public Clock clock() {
            return Clock.fixed(AGORA, ZONE);
        }
    }
}
