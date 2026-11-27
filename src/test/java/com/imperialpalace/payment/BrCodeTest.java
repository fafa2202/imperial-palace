package com.imperialpalace.payment;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** BR Code do PIX: formato EMV do Banco Central com CRC16 válido. */
class BrCodeTest {

    @Test
    void geraBrCodeComCrcValido() {
        String copiaCola = BrCode.gerar("demo@imperialpalace.com", new BigDecimal("1716.00"), "IPabc123");
        assertTrue(copiaCola.startsWith("000201"), "começa com o indicador de formato: " + copiaCola);
        assertTrue(copiaCola.contains("br.gov.bcb.pix"), "tem o GUI do PIX");
        assertTrue(copiaCola.contains("986"), "moeda 986 (BRL)");
        assertTrue(copiaCola.contains("1716.00"), "tem o valor");
        assertTrue(BrCode.crcValido(copiaCola), "CRC16 deve conferir: " + copiaCola);
    }

    @Test
    void crcDetectaAlteracao() {
        String copiaCola = BrCode.gerar("demo@imperialpalace.com", new BigDecimal("100.00"), "IPxyz");
        String adulterado = copiaCola.replace("100.00", "999.00");
        assertFalse(BrCode.crcValido(adulterado), "mudar o valor quebra o CRC");
        assertFalse(BrCode.crcValido("00020126580014BR.GOV.BCB.PIX0136DEMO6304FFFF"));
        assertFalse(BrCode.crcValido(null));
    }

    @Test
    void demoPaymentProviderGeraPixValido() {
        DemoPaymentProvider demo = new DemoPaymentProvider();
        PaymentProvider.PaymentResult resultado = demo.criarPix("abc123", new BigDecimal("500.00"));
        assertTrue(resultado.aprovado());
        assertTrue(BrCode.crcValido(resultado.pixCopiaCola()),
                "o PIX de demonstração tem BR Code válido: " + resultado.pixCopiaCola());
    }
}
