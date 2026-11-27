package com.imperialpalace.payment;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Provedor REAL (Mercado Pago) — stub documentado, pronto para ativar.
 *
 * NÃO está ativo por padrão. Para ativar:
 * 1. Criar uma conta Negócio no Mercado Pago e cadastrar uma chave PIX.
 * 2. Em "Suas integrações" copiar o Access Token de PRODUÇÃO.
 * 3. Rodar com as variáveis de ambiente:
 *      PAYMENT_PROVIDER=mercadopago
 *      MP_ACCESS_TOKEN=<seu access token — nunca cole no código nem no chat>
 * 4. Configurar o webhook do Mercado Pago apontando para
 *      POST https://seu-dominio/api/webhooks/mercadopago
 *    O Mercado Pago confirma o pagamento por esse webhook; só então o
 *    sistema libera a chave digital e marca a reserva como paga no painel.
 *
 * Documentação oficial: developers.mercadopago.com.br — Checkout API
 * (cartão tokenizado via MercadoPago.js) e PIX (POST /v1/payments com
 * payment_method_id "pix" e date_of_expiration de 30 minutos).
 *
 * IMPORTANTE: no modo real o front deve enviar um token de cartão gerado
 * pelo MercadoPago.js, nunca o número do cartão. Este stub recebe o token
 * no campo "ultimos4Digitos" apenas como ponto de integração — complete
 * a chamada com o SDK oficial antes de ir para produção.
 */
public class MercadoPagoPaymentProvider implements PaymentProvider {

    private static final String API = "https://api.mercadopago.com";
    private final String accessToken;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public MercadoPagoPaymentProvider(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalStateException(
                    "MP_ACCESS_TOKEN não configurado. Defina a variável de ambiente "
                    + "MP_ACCESS_TOKEN com o Access Token de produção do Mercado Pago.");
        }
        this.accessToken = accessToken;
    }

    @Override
    public String nome() {
        return "MERCADO_PAGO";
    }

    @Override
    public PaymentResult cobrarCartao(String reservaId, BigDecimal valor,
                                      String tokenOuUltimos4, int parcelas) {
        // TODO (ativação real): trocar este corpo pelo SDK oficial do Mercado Pago
        // para Java (mercadopago/sdk-java) ou pela chamada POST /v1/payments com
        // "token" = token gerado pelo MercadoPago.js e "installments" = parcelas.
        // Mantido como chamada REST direta para não exigir o SDK no pom.xml.
        String corpo = """
                {"transaction_amount": %s, "token": "%s", "installments": %d,
                 "payment_method_id": "visa",
                 "description": "Imperial Palace — reserva %s",
                 "external_reference": "%s"}"""
                .formatted(valor, tokenOuUltimos4, parcelas, reservaId, reservaId);
        return enviar("/v1/payments", corpo);
    }

    @Override
    public PaymentResult criarPix(String reservaId, BigDecimal valor) {
        // date_of_expiration = 30 minutos, conforme a regra do quadro.
        // O campo é preenchido pelo HotelService no momento da criação;
        // aqui fica o formato esperado pela API.
        String corpo = """
                {"transaction_amount": %s, "payment_method_id": "pix",
                 "description": "Imperial Palace — reserva %s",
                 "external_reference": "%s",
                 "date_of_expiration": "%s"}"""
                .formatted(valor, reservaId, reservaId,
                        java.time.OffsetDateTime.now().plusMinutes(30).toString());
        PaymentResult resultado = enviar("/v1/payments", corpo);
        if (resultado.aprovado() && resultado.pixCopiaCola() == null) {
            // A API devolve o copia-e-cola em point_of_interaction.transaction_data.qr_code.
            // Sem o SDK, a extração completa fica para a ativação (ver README).
            return new PaymentResult(true,
                    "PIX criado no Mercado Pago — copie o QR Code da resposta da API.",
                    resultado.autorizacao(), null);
        }
        return resultado;
    }

    private PaymentResult enviar(String caminho, String corpoJson) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(API + caminho))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .header("X-Idempotency-Key", java.util.UUID.randomUUID().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(corpoJson))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            String corpo = resp.body() == null ? "" : resp.body();
            if (resp.statusCode() == 201 && corpo.contains("\"approved\"")) {
                return PaymentResult.aprovado("MP-" + extrairId(corpo));
            }
            if (resp.statusCode() == 201 && corpo.contains("\"pending\"")) {
                return PaymentResult.pix(extrairQrCode(corpo));
            }
            return PaymentResult.recusado("Mercado Pago devolveu HTTP " + resp.statusCode());
        } catch (Exception e) {
            return PaymentResult.recusado("Falha ao falar com o Mercado Pago: " + e.getMessage());
        }
    }

    private static String extrairId(String json) {
        int i = json.indexOf("\"id\":");
        return i < 0 ? "?" : json.substring(i + 5, Math.min(json.length(), i + 20)).replaceAll("[^0-9]", "");
    }

    private static String extrairQrCode(String json) {
        int i = json.indexOf("\"qr_code\":\"");
        if (i < 0) return null;
        int fim = json.indexOf('"', i + 11);
        return fim < 0 ? null : json.substring(i + 11, fim);
    }
}
