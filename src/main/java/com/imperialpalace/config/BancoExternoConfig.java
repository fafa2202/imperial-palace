package com.imperialpalace.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Banco externo via {@code DATABASE_URL} (§69).
 *
 * No plano grátis do Render o disco é temporário: quando o serviço dorme,
 * reinicia ou faz deploy, o arquivo do H2 some — e junto vão contas
 * criadas, sessões e reservas (foi o bug relatado em 17/12/2026: login
 * some depois de ~30 min e a hospedagem volta a ficar livre).
 *
 * A correção de verdade é o banco morar FORA do serviço: um Postgres
 * (Render Postgres, Neon, Supabase...) ligado pela variável de ambiente
 * {@code DATABASE_URL} no formato {@code postgres://usuario:senha@host:5432/banco}.
 * Este post-processor traduz para JDBC. Sem {@code DATABASE_URL}, segue o
 * H2 em arquivo (desenvolvimento local), sem mudar nada.
 */
public class BancoExternoConfig implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String databaseUrl = environment.getProperty("DATABASE_URL");
        if (databaseUrl == null || databaseUrl.isBlank()) return;
        Map<String, Object> props = traduzir(databaseUrl.trim());
        if (!props.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource("bancoExterno", props));
        }
    }

    /** postgres://user:pass@host:port/db -> spring.datasource.* (JDBC). */
    public static Map<String, Object> traduzir(String databaseUrl) {
        Map<String, Object> props = new HashMap<>();
        try {
            URI uri = URI.create(databaseUrl);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
            if (!scheme.equals("postgres") && !scheme.equals("postgresql")) return props;
            int porta = uri.getPort() > 0 ? uri.getPort() : 5432;
            String caminho = uri.getPath() == null ? "" : uri.getPath();
            String jdbc = "jdbc:postgresql://" + uri.getHost() + ":" + porta + caminho
                    + "?sslmode=prefer";
            props.put("spring.datasource.url", jdbc);
            props.put("spring.datasource.driver-class-name", "org.postgresql.Driver");
            String userInfo = uri.getUserInfo();
            if (userInfo != null && !userInfo.isBlank()) {
                String[] partes = userInfo.split(":", 2);
                props.put("spring.datasource.username",
                        URLDecoder.decode(partes[0], StandardCharsets.UTF_8));
                if (partes.length > 1) {
                    props.put("spring.datasource.password",
                            URLDecoder.decode(partes[1], StandardCharsets.UTF_8));
                }
            }
        } catch (RuntimeException ignorado) {
            // URL inválida: mantém o H2 local em vez de derrubar a subida.
            return new HashMap<>();
        }
        return props;
    }
}
