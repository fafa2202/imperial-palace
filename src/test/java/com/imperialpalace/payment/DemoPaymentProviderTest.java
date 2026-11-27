package com.imperialpalace.payment;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoPaymentProviderTest {

    private final DemoPaymentProvider demo = new DemoPaymentProvider();

    @Test
    void cartaoTeste4111_aprova() {
        var resultado = demo.cobrarCartao("abc123", new BigDecimal("1000.00"), "1111", 1);
        assertTrue(resultado.aprovado());
    }

    @Test
    void cartaoTeste0002_recusa() {
        var resultado = demo.cobrarCartao("abc123", new BigDecimal("1000.00"), "0002", 1);
        assertFalse(resultado.aprovado());
        assertTrue(resultado.motivo().toLowerCase().contains("recusado"));
    }

    @Test
    void luhn_validaFormatoDoCartaoDeTeste() {
        assertTrue(DemoPaymentProvider.luhnValido("4111111111111111"));
        assertTrue(DemoPaymentProvider.luhnValido("4000000000000002"));
        assertFalse(DemoPaymentProvider.luhnValido("1234567890123456"));
    }
}
