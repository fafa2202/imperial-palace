package com.imperialpalace.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Escolhe o provedor de pagamento pela configuração (nunca no código):
 * - PAYMENT_PROVIDER / pagamento.provedor não definido ou "demo" → Demonstração (padrão)
 * - PAYMENT_PROVIDER=mercadopago → Mercado Pago real (exige MP_ACCESS_TOKEN)
 * - PAYMENT_PROVIDER=asaas → Asaas real (exige ASAAS_API_KEY; sem a chave,
 *   volta para DEMO com um aviso no log, sem quebrar o site)
 *
 * Asaas: ASAAS_SANDBOX=true|false (padrão true — seguro), ASAAS_BASE_URL
 * (opcional, para apontar para um servidor de testes) e ASAAS_WEBHOOK_TOKEN
 * (token do webhook POST /api/asaas/webhook, lido pelo controller).
 */
@Configuration
public class PaymentConfig {

    private static final Logger log = LoggerFactory.getLogger(PaymentConfig.class);

    @Bean
    public PaymentProvider paymentProvider(Environment env) {
        String provedor = prop(env, "pagamento.provedor", "PAYMENT_PROVIDER", "demo");
        String mpToken = prop(env, "mercadopago.access-token", "MP_ACCESS_TOKEN", null);
        String asaasChave = prop(env, "asaas.api-key", "ASAAS_API_KEY", null);
        boolean asaasSandbox = Boolean.parseBoolean(
                prop(env, "asaas.sandbox", "ASAAS_SANDBOX", "true"));
        String asaasBaseUrl = prop(env, "asaas.base-url", "ASAAS_BASE_URL", null);
        return criarProvedor(provedor, mpToken, asaasChave, asaasSandbox, asaasBaseUrl);
    }

    /** Fábrica testável (sem ler o ambiente): a regra de fallback vive aqui. */
    static PaymentProvider criarProvedor(String provedor, String mpToken,
                                         String asaasChave, boolean asaasSandbox, String asaasBaseUrl) {
        if ("asaas".equalsIgnoreCase(provedor)) {
            if (asaasChave == null || asaasChave.isBlank()) {
                log.warn("PAYMENT_PROVIDER=asaas, mas ASAAS_API_KEY não configurada "
                        + "— voltando para o modo DEMONSTRAÇÃO.");
                return new DemoPaymentProvider();
            }
            return new AsaasPaymentProvider(asaasChave, asaasSandbox, asaasBaseUrl);
        }
        if ("mercadopago".equalsIgnoreCase(provedor)) {
            return new MercadoPagoPaymentProvider(mpToken);
        }
        return new DemoPaymentProvider();
    }

    /** Propriedade Spring (application.properties) ou variável de ambiente. */
    static String prop(Environment env, String chaveSpring, String chaveEnv, String padrao) {
        String v = env.getProperty(chaveSpring);
        if (v == null || v.isBlank()) v = env.getProperty(chaveEnv);
        return (v == null || v.isBlank()) ? padrao : v;
    }
}
