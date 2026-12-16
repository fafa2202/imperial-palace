package com.imperialpalace.web;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite de requisições em memória (janela deslizante) para os endpoints
 * públicos sensíveis: login, cadastro, consulta de reserva, esqueci-senha
 * e chat. Estourar o limite devolve 429 com mensagem legível.
 */
@Component
public class RateLimiter {

    private final Map<String, Deque<Instant>> eventos = new ConcurrentHashMap<>();

    /** Registra uma tentativa; lança 429 (IllegalState com prefixo) se passar do teto. */
    public synchronized void verificar(String chave, int maximo, Duration janela) {
        Instant agora = Instant.now();
        Deque<Instant> fila = eventos.computeIfAbsent(chave, k -> new ArrayDeque<>());
        Instant limite = agora.minus(janela);
        while (!fila.isEmpty() && fila.peekFirst().isBefore(limite)) fila.pollFirst();
        if (fila.size() >= maximo) {
            throw new MuitasRequisicoesException(
                    "Muitas tentativas em pouco tempo. Aguarde um pouco e tente de novo.");
        }
        fila.addLast(agora);
        if (eventos.size() > 50_000) {
            eventos.entrySet().removeIf(e -> e.getValue().isEmpty()
                    || e.getValue().peekLast().isBefore(agora.minus(Duration.ofHours(1))));
        }
    }

    public static class MuitasRequisicoesException extends RuntimeException {
        public MuitasRequisicoesException(String mensagem) { super(mensagem); }
    }
}
