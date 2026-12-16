package com.imperialpalace.service;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Presença em tempo real: quantas sessões estão com o site aberto e
 * quantas estão vendo cada quarto.
 *
 * <p>Dados REAIS, não inventados: cada aba aberta manda um heartbeat com
 * um id de sessão próprio; a contagem é o número de sessões ativas.
 * Sozinho no site, mostra 1 — e isso é o certo.</p>
 *
 * <p>Presença é efêmera e fica só em memória (não vai para o banco):
 * cada heartbeat atualiza o "visto por último" da sessão; sessões sem
 * heartbeat há mais de {@link #TTL} somem da contagem na próxima
 * leitura.</p>
 */
@Service
public class PresencaService {

    /** Sem heartbeat há mais de 90 s, a sessão some da contagem. */
    public static final Duration TTL = Duration.ofSeconds(90);

    private final Clock clock;
    private final Map<String, SessaoPresenca> sessoes = new ConcurrentHashMap<>();

    public PresencaService(Clock clock) {
        this.clock = clock;
    }

    public record SessaoPresenca(String sessaoId, Integer quarto, Instant ultimoVisto) {
    }

    /** Registra (ou renova) uma sessão; quarto = o quarto que ela está vendo, ou null. */
    /** Teto de sessões simultâneas (anti-DoS de presença). */
    public static final int MAX_SESSOES = 10_000;

    public void heartbeat(String sessaoId, Integer quarto) {
        if (sessaoId == null || sessaoId.isBlank() || sessaoId.length() > 64) {
            throw new IllegalArgumentException("Sessão inválida.");
        }
        if (quarto != null && (quarto < 100 || quarto > 999)) {
            throw new IllegalArgumentException("Quarto inválido.");
        }
        expirar();
        if (!sessoes.containsKey(sessaoId) && sessoes.size() >= MAX_SESSOES) {
            throw new IllegalStateException("Presença cheia no momento. Tente de novo em instantes.");
        }
        sessoes.put(sessaoId, new SessaoPresenca(sessaoId, quarto, Instant.now(clock)));
    }

    /**
     * Contagem atual: {"online": N, "porQuarto": {"402": 2, ...}}.
     * "online" é o nº de sessões ativas; "porQuarto[X]" é o nº de
     * sessões cujo quarto atual é X. Só entram quartos com alguém vendo.
     */
    public Map<String, Object> online() {
        expirar();
        Map<String, Integer> porQuarto = new LinkedHashMap<>();
        for (SessaoPresenca s : sessoes.values()) {
            if (s.quarto() != null) {
                porQuarto.merge(String.valueOf(s.quarto()), 1, Integer::sum);
            }
        }
        return Map.of("online", sessoes.size(), "porQuarto", porQuarto);
    }

    private void expirar() {
        Instant limite = Instant.now(clock).minus(TTL);
        sessoes.entrySet().removeIf(e -> e.getValue().ultimoVisto().isBefore(limite));
    }
}
