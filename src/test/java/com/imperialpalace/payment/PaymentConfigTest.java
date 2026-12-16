package com.imperialpalace.payment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Escolha do provedor pela configuração — FAIL-SAFE:
 * - "asaas" sem chave → ERRO (não cai em DEMO fingindo que cobra);
 * - provedor com typo → ERRO claro (não cai em DEMO);
 * - base URL http fora de localhost → ERRO (exige https);
 * - sandbox: só "false" explícito é produção; typo é erro.
 */
class PaymentConfigTest {

    @Test
    void asaasSemChaveDaErro() {
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("asaas", null, null, true, null));
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("asaas", null, "   ", true, null));
    }

    @Test
    void asaasComChaveCriaProvedorAsaas() {
        PaymentProvider p = PaymentConfig.criarProvedor("asaas", null, "test-key", true,
                "http://localhost:9/v3");
        assertEquals("ASAAS", p.nome());
        assertEquals("http://localhost:9/v3", ((AsaasPaymentProvider) p).baseUrl());
    }

    @Test
    void baseUrlHttpForaDeLocalhostDaErro() {
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("asaas", null, "test-key", true,
                        "http://api.asaas.com/v3"));
    }

    @Test
    void demoEPadraoEProvedorComTypoDaErro() {
        assertEquals("DEMO", PaymentConfig.criarProvedor("demo", null, null, true, null).nome());
        assertEquals("DEMO", PaymentConfig.criarProvedor(null, null, null, true, null).nome());
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("qualquer-outro", null, null, true, null));
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("asas", null, null, true, null));
    }

    @Test
    void mercadoPagoSemTokenRecusa() {
        assertThrows(IllegalStateException.class,
                () -> PaymentConfig.criarProvedor("mercadopago", null, null, true, null));
    }

    @Test
    void sandboxFailSafe() {
        assertTrue(PaymentConfig.parseSandbox(null));
        assertTrue(PaymentConfig.parseSandbox(""));
        assertTrue(PaymentConfig.parseSandbox("true"));
        assertFalse(PaymentConfig.parseSandbox("false"));
        // Typo NÃO liga produção: é erro.
        assertThrows(IllegalStateException.class, () -> PaymentConfig.parseSandbox("flase"));
        assertThrows(IllegalStateException.class, () -> PaymentConfig.parseSandbox("nao"));
    }
}
