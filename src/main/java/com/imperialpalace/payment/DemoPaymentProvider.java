package com.imperialpalace.payment;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Pagamento de DEMONSTRAÇÃO — só para apresentar o site.
 * Não cobra nada, não fala com banco nenhum e não guarda dado de cartão.
 *
 * Cartões de teste (nunca use um cartão de verdade aqui):
 * - 4111 1111 1111 1111 → aprova
 * - 4000 0000 0000 0002 → recusa (trava de calote)
 * - qualquer outro número válido pelo algoritmo de Luhn → aprova
 * - número inválido pelo Luhn → recusa por dado inválido
 *
 * PIX de demonstração: o "copia e cola" é um BR Code válido no padrão do
 * Banco Central (com CRC16 correto), mas a chave é de exemplo — nenhum
 * valor é cobrado e nenhum aplicativo de banco vai concluir o pagamento.
 * O QR Code gerado a partir dele é um QR válido.
 */
public class DemoPaymentProvider implements PaymentProvider {

    @Override
    public String nome() {
        return "DEMO";
    }

    /** Demonstração: o PIX confirma na hora (não há cobrança real). */
    @Override
    public boolean confirmacaoImediataPix() {
        return true;
    }

    @Override
    public PaymentResult cobrarCartao(String reservaId, BigDecimal valor,
                                      String ultimos4Digitos, int parcelas) {
        if (ultimos4Digitos == null || ultimos4Digitos.length() != 4) {
            return PaymentResult.recusado("Informe os 4 últimos dígitos do cartão de teste.");
        }
        if ("0002".equals(ultimos4Digitos)) {
            return PaymentResult.recusado(
                    "Cartão recusado (demonstração). Tente outro cartão ou pague com PIX — "
                    + "a reserva continua aguardando pagamento e o check-in e a chave digital "
                    + "ficam bloqueados até a confirmação do pagamento.");
        }
        return PaymentResult.aprovado("DEMO-AUT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
    }

    /** Chave PIX de demonstração (exemplo — nenhuma cobrança real). */
    public static final String CHAVE_PIX_DEMO = "demo@imperialpalace.com";

    @Override
    public PaymentResult criarPix(String reservaId, BigDecimal valor) {
        String copiaCola = BrCode.gerar(CHAVE_PIX_DEMO, valor, "IP" + reservaId);
        return PaymentResult.pix(copiaCola);
    }

    /** Algoritmo de Luhn — usado só para validar o formato do cartão de teste. */
    public static boolean luhnValido(String numero) {
        if (numero == null) return false;
        String digitos = numero.replaceAll("\\D", "");
        if (digitos.length() < 13 || digitos.length() > 19) return false;
        int soma = 0;
        boolean dobrar = false;
        for (int i = digitos.length() - 1; i >= 0; i--) {
            int d = digitos.charAt(i) - '0';
            if (dobrar) {
                d *= 2;
                if (d > 9) d -= 9;
            }
            soma += d;
            dobrar = !dobrar;
        }
        return soma % 10 == 0;
    }
}
