package com.imperialpalace.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Escolhe o provedor de pagamento pela configuração (nunca no código):
 * - PAYMENT_PROVIDER / pagamento.provedor ausente ou "demo" → Demonstração
 * - PAYMENT_PROVIDER=mercadopago → Mercado Pago real (exige MP_ACCESS_TOKEN)
 * - PAYMENT_PROVIDER=asaas → Asaas real (exige ASAAS_API_KEY)
 *
 * Fail-safe (auditoria de qualidade): provedor desconhecido (typo) é ERRO claro e o app não
 * sobe — nunca cai em DEMO em silêncio achando que está cobrando, nem o
 * contrário. ASAAS_SANDBOX: só "false" explícito liga a produção;
 * "true"/ausente = sandbox; qualquer outro valor é erro. ASAAS_BASE_URL
 * precisa ser https (http só em localhost, para testes).
 */
@Configuration
public class PaymentConfig {

    private static final Logger log = LoggerFactory.getLogger(PaymentConfig.class);

    @Bean
    public PaymentProvider paymentProvider(Environment env) {
        String provedor = prop(env, "pagamento.provedor", "PAYMENT_PROVIDER", "demo");
        String mpToken = prop(env, "mercadopago.access-token", "MP_ACCESS_TOKEN", null);
        String asaasChave = prop(env, "asaas.api-key", "ASAAS_API_KEY", null);
        boolean asaasSandbox = parseSandbox(prop(env, "asaas.sandbox", "ASAAS_SANDBOX", null));
        String asaasBaseUrl = prop(env, "asaas.base-url", "ASAAS_BASE_URL", null);
        PaymentProvider p = criarProvedor(provedor, mpToken, asaasChave, asaasSandbox, asaasBaseUrl);
        log.info("Provedor de pagamento ativo: {}{}", p.nome(),
                "ASAAS".equals(p.nome()) ? (asaasSandbox ? " (sandbox)" : " (PRODUÇÃO)") : "");
        return p;
    }

    /**
     * ASAAS_SANDBOX fail-safe: ausente/vazio/"true" = sandbox (seguro);
     * só "false" explícito = produção; qualquer outro valor (typo como
     * "flase", "nao", "0") é erro de configuração — nunca produção por
     * acidente.
     */
    static boolean parseSandbox(String valor) {
        if (valor == null || valor.isBlank()) return true;
        String v = valor.trim().toLowerCase();
        if ("true".equals(v)) return true;
        if ("false".equals(v)) return false;
        throw new IllegalStateException(
                "ASAAS_SANDBOX inválido: \"" + valor + "\". Use true (sandbox, padrão seguro) "
                        + "ou false explícito (produção, cobrança real).");
    }

    /** Base URL do Asaas precisa ser https (http só em localhost p/ testes). */
    static void validarBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) return;
        String u = baseUrl.trim().toLowerCase();
        if (u.startsWith("https://")) return;
        if (u.startsWith("http://localhost") || u.startsWith("http://127.0.0.1")) return;
        throw new IllegalStateException(
                "ASAAS_BASE_URL precisa ser https (a chave da API não pode viajar em http): " + baseUrl);
    }

    /** Fábrica testável (sem ler o ambiente). */
    static PaymentProvider criarProvedor(String provedor, String mpToken,
                                         String asaasChave, boolean asaasSandbox, String asaasBaseUrl) {
        String p = provedor == null ? "" : provedor.trim().toLowerCase();
        switch (p) {
            case "", "demo" -> {
                return new DemoPaymentProvider();
            }
            case "asaas" -> {
                if (asaasChave == null || asaasChave.isBlank()) {
                    throw new IllegalStateException(
                            "PAYMENT_PROVIDER=asaas, mas ASAAS_API_KEY não está configurada. "
                                    + "Defina a chave ou volte para PAYMENT_PROVIDER=demo.");
                }
                validarBaseUrl(asaasBaseUrl);
                return new AsaasPaymentProvider(asaasChave, asaasSandbox, asaasBaseUrl);
            }
            case "mercadopago" -> {
                return new MercadoPagoPaymentProvider(mpToken);
            }
            default -> throw new IllegalStateException(
                    "PAYMENT_PROVIDER desconhecido: \"" + provedor + "\". "
                            + "Valores aceitos: demo, asaas, mercadopago.");
        }
    }

    /** Propriedade Spring (application.properties) ou variável de ambiente. */
    static String prop(Environment env, String chaveSpring, String chaveEnv, String padrao) {
        String v = env.getProperty(chaveSpring);
        if (v == null || v.isBlank()) v = env.getProperty(chaveEnv);
        return (v == null || v.isBlank()) ? padrao : v;
    }
}
