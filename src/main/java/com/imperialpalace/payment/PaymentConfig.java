package com.imperialpalace.payment;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Escolhe o provedor de pagamento pela variável de ambiente:
 * - PAYMENT_PROVIDER não definida ou "demo" → Demonstração (padrão)
 * - PAYMENT_PROVIDER=mercadopago → Mercado Pago real (exige MP_ACCESS_TOKEN)
 */
@Configuration
public class PaymentConfig {

    @Bean
    public PaymentProvider paymentProvider() {
        String provedor = System.getenv("PAYMENT_PROVIDER");
        if ("mercadopago".equalsIgnoreCase(provedor)) {
            return new MercadoPagoPaymentProvider(System.getenv("MP_ACCESS_TOKEN"));
        }
        return new DemoPaymentProvider();
    }
}
