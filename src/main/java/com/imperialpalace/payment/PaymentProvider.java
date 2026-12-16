package com.imperialpalace.payment;

import java.math.BigDecimal;

/**
 * Contrato de pagamento. O site nasce com o DemoPaymentProvider ativo
 * (demonstração, sem cobrança real) e pode trocar para um provedor real
 * definindo PAYMENT_PROVIDER no ambiente — nunca no código:
 * - PAYMENT_PROVIDER=mercadopago + MP_ACCESS_TOKEN
 * - PAYMENT_PROVIDER=asaas + ASAAS_API_KEY (+ ASAAS_SANDBOX=true por padrão)
 *
 * REGRA DE SEGURANÇA (modo demo / Mercado Pago): nenhum número de cartão
 * completo chega aqui — o front envia só os últimos 4 dígitos ou um token.
 * EXCEÇÃO (Asaas): o Asaas não tem tokenização no navegador, então o número
 * do cartão chega ao nosso servidor e é tokenizado lá (cobrarCartaoDados).
 * O número vive só na memória da requisição: nunca é guardado no banco,
 * nunca vai para log e nunca volta na resposta.
 */
public interface PaymentProvider {

    String nome();

    PaymentResult cobrarCartao(String reservaId, BigDecimal valor,
                               String ultimos4Digitos, int parcelas);

    PaymentResult criarPix(String reservaId, BigDecimal valor);

    /** Dados do pagador (para criar o cliente no provedor real). */
    record Pagador(String nome, String documento, String documentoTipo, String email,
                   String telefone, String clienteExternoId, String remoteIp) {
    }

    /** Dados completos do cartão — só vivem na memória da requisição. */
    record CartaoDados(String numero, String titular, String validade, String cvv) {
        public String digitos() {
            return numero == null ? "" : numero.replaceAll("\\D", "");
        }

        public String ultimos4() {
            String d = digitos();
            return d.length() >= 4 ? d.substring(d.length() - 4) : d;
        }

        /** Mês (MM) de uma validade "MM/AA". */
        public String mesValidade() {
            String v = validade == null ? "" : validade.replaceAll("[^0-9]", "");
            return v.length() >= 2 ? v.substring(0, 2) : "";
        }

        /** Ano com 4 dígitos de uma validade "MM/AA". */
        public String anoValidade() {
            String v = validade == null ? "" : validade.replaceAll("[^0-9]", "");
            if (v.length() < 4) return "";
            int ano = Integer.parseInt(v.substring(2, 4));
            return String.valueOf(2000 + ano);
        }
    }

    /** PIX com os dados do pagador (o provedor real cria o cliente antes). */
    default PaymentResult criarPix(String reservaId, BigDecimal valor, Pagador pagador) {
        return criarPix(reservaId, valor);
    }

    /** Cartão com os dados completos (tokenização no servidor, Asaas). */
    default PaymentResult cobrarCartaoDados(String reservaId, BigDecimal valor,
                                            CartaoDados cartao, Pagador pagador, int parcelas) {
        return cobrarCartao(reservaId, valor, cartao.ultimos4(), parcelas);
    }

    /** Cartão salvo: cobra com o token guardado no provedor (Asaas). */
    default PaymentResult cobrarCartaoToken(String reservaId, BigDecimal valor,
                                            String token, Pagador pagador, int parcelas) {
        return PaymentResult.recusado(
                "Pagamento com cartão salvo não disponível neste provedor — digite o número do cartão.");
    }

    /** Status atual de uma cobrança externa ("pay_..."). */
    default String consultarStatusPagamento(String pagamentoExternoId) {
        return consultarPagamento(pagamentoExternoId).status();
    }

    /** Cobrança externa consultada no provedor: status, referência e valor. */
    record PagamentoExterno(String status, String externalReference, BigDecimal valor) {}

    /**
     * Consulta a cobrança no provedor para conferir status, reserva
     * (externalReference) e valor antes de confirmar um webhook/polling —
     * nunca confirmar só pelo que o corpo do webhook diz.
     */
    default PagamentoExterno consultarPagamento(String pagamentoExternoId) {
        return new PagamentoExterno("DESCONHECIDO", null, null);
    }

    /** Cancela uma cobrança externa pendente (best-effort; o padrão não faz nada). */
    default void cancelarPagamento(String pagamentoExternoId) {
    }

    /**
     * Reembolsa (total ou parcial) uma cobrança externa já paga. Devolve
     * true quando o provedor confirmou o reembolso. O padrão não reembolsa
     * (o valor fica só registrado) — o Asaas reembolsa de verdade pela API.
     */
    default boolean reembolsar(String pagamentoExternoId, BigDecimal valor) {
        return false;
    }

    /** O PIX deste provedor confirma na hora (só a demonstração). */
    default boolean confirmacaoImediataPix() {
        return false;
    }

    record PaymentResult(boolean aprovado, String motivo, String autorizacao, String pixCopiaCola,
                         String pixQrCodeImagem, String pagamentoExternoId,
                         String clienteExternoId, String cartaoToken) {
        public PaymentResult(boolean aprovado, String motivo, String autorizacao, String pixCopiaCola) {
            this(aprovado, motivo, autorizacao, pixCopiaCola, null, null, null, null);
        }

        public static PaymentResult aprovado(String autorizacao) {
            return new PaymentResult(true, "Pagamento aprovado", autorizacao, null);
        }

        public static PaymentResult aprovado(String autorizacao, String cartaoToken) {
            return new PaymentResult(true, "Pagamento aprovado", autorizacao,
                    null, null, null, null, cartaoToken);
        }

        /** Aprovado com o id da cobrança externa (para reembolso depois). */
        public static PaymentResult aprovadoExterno(String autorizacao, String pagamentoExternoId,
                                                    String clienteExternoId, String cartaoToken) {
            return new PaymentResult(true, "Pagamento aprovado", autorizacao,
                    null, null, pagamentoExternoId, clienteExternoId, cartaoToken);
        }

        public static PaymentResult recusado(String motivo) {
            return new PaymentResult(false, motivo, null, null);
        }

        public static PaymentResult pix(String pixCopiaCola) {
            return new PaymentResult(true, "PIX gerado. Aguardando pagamento.", null, pixCopiaCola);
        }

        public static PaymentResult pix(String pixCopiaCola, String pixQrCodeImagem,
                                        String pagamentoExternoId, String clienteExternoId) {
            return new PaymentResult(true, "PIX gerado. Aguardando pagamento.", null,
                    pixCopiaCola, pixQrCodeImagem, pagamentoExternoId, clienteExternoId, null);
        }
    }
}
