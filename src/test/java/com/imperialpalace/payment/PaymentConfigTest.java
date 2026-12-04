package com.imperialpalace.payment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Escolha do provedor pela configuração (PaymentConfig.criarProvedor):
 * - "asaas" sem chave → volta para DEMO (o site não quebra);
 * - "asaas" com chave → AsaasPaymentProvider (com a base URL configurada);
 * - "demo" (ou qualquer outro) → DemoPaymentProvider;
 * - "mercadopago" sem token → recusa (mesma regra de antes).
 */
class PaymentConfigTest {

    @Test
    void asaasSemChaveVoltaParaDemo() {
        PaymentProvider p = PaymentConfig.criarProvedor("asaas", null, null, true, null);
        assertEquals("DEMO", p.nome());
        PaymentProvider p2 = PaymentConfig.criarProvedor("asaas", null, "   ", true, null);
        assertEquals("DEMO", p2.nome());
    }

    @Test
    void asaasComChaveCriaProvedorAsaas() {
        PaymentProvider p = PaymentConfig.criarProvedor("asaas", null, "test-key", true,
                "http://localhost:9/v3");
        assertEquals("ASAAS", p.nome());
        assertEquals("http://localhost:9/v3", ((AsaasPaymentProvider) p).baseUrl());
    }

    @Test
    void demoEPadrao() {
        assertEquals("DEMO", PaymentConfig.criarProvedor("demo", null, null, true, null).nome());
        assertEquals("DEMO", PaymentConfig.criarProvedor(null, null, null, true, null).nome());
        assertEquals("DEMO", PaymentConfig.criarProvedor("qualquer-outro", null, null, true, null).nome());
    }

    @Test
    void mercadoPagoSemTokenRecusa() {
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("mercadopago", null, null, true, null));
    }
}
