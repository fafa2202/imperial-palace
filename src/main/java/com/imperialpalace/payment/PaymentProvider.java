package com.imperialpalace.payment;

import java.math.BigDecimal;

/**
 * Contrato de pagamento. O site nasce com o DemoPaymentProvider ativo
 * (demonstração, sem cobrança real) e pode trocar para o
 * MercadoPagoPaymentProvider definindo PAYMENT_PROVIDER=mercadopago
 * e MP_ACCESS_TOKEN no ambiente — nunca no código.
 *
 * REGRA DE SEGURANÇA: nenhum número de cartão completo chega aqui.
 * O front envia só os últimos 4 dígitos (demonstração) ou, no modo real,
 * um token gerado pelo MercadoPago.js / Stripe.js.
 */
public interface PaymentProvider {

    String nome();

    PaymentResult cobrarCartao(String reservaId, BigDecimal valor,
                               String ultimos4Digitos, int parcelas);

    PaymentResult criarPix(String reservaId, BigDecimal valor);

    record PaymentResult(boolean aprovado, String motivo, String autorizacao, String pixCopiaCola) {
        public static PaymentResult aprovado(String autorizacao) {
            return new PaymentResult(true, "Pagamento aprovado", autorizacao, null);
        }
        public static PaymentResult recusado(String motivo) {
            return new PaymentResult(false, motivo, null, null);
        }
        public static PaymentResult pix(String pixCopiaCola) {
            return new PaymentResult(true, "PIX gerado. Aguardando pagamento.", null, pixCopiaCola);
        }
    }
}
