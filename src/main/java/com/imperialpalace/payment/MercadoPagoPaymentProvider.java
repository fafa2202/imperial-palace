package com.imperialpalace.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Provedor REAL (Mercado Pago, Checkout API).
 *
 * Ativação (nunca cole o token no código):
 *   PAYMENT_PROVIDER=mercadopago MP_ACCESS_TOKEN=<token> MP_WEBHOOK_SECRET=<segredo>
 * O webhook POST /api/webhooks/mercadopago só confirma pagamento com a
 * assinatura x-signature válida (HMAC do segredo) E com a cobrança
 * conferida na API (status approved + external_reference + valor) —
 * sem MP_WEBHOOK_SECRET configurado, o webhook recusa tudo.
 *
 * JSON sempre via Jackson (nunca concatenação de string) e
 * X-Idempotency-Key determinística por reserva+valor: repetir a mesma
 * cobrança não cobra duas vezes.
 */
public class MercadoPagoPaymentProvider implements PaymentProvider {

    private static final String API = "https://api.mercadopago.com";
    private final String accessToken;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public MercadoPagoPaymentProvider(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalStateException(
                    "MP_ACCESS_TOKEN não configurado. Defina a variável de ambiente "
                            + "MP_ACCESS_TOKEN com o Access Token do Mercado Pago.");
        }
        this.accessToken = accessToken;
    }

    @Override
    public String nome() {
        return "MERCADO_PAGO";
    }

    /** Chave de idempotência determinística: mesma reserva+valor = mesma cobrança. */
    static String idempotencyKey(String reservaId, BigDecimal valor, String tipo) {
        String base = "imperial-palace:" + tipo + ":" + reservaId + ":"
                + (valor == null ? "0" : valor.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        return UUID.nameUUIDFromBytes(base.getBytes(StandardCharsets.UTF_8)).toString();
    }

    @Override
    public PaymentResult cobrarCartao(String reservaId, BigDecimal valor,
                                      String tokenOuUltimos4, int parcelas) {
        ObjectNode corpo = json.createObjectNode();
        corpo.put("transaction_amount", valor.setScale(2, java.math.RoundingMode.HALF_UP));
        corpo.put("token", tokenOuUltimos4);
        corpo.put("installments", Math.max(1, parcelas));
        corpo.put("description", "Imperial Palace — reserva " + reservaId);
        corpo.put("external_reference", reservaId);
        return enviar("/v1/payments", corpo, idempotencyKey(reservaId, valor, "cartao"));
    }

    @Override
    public PaymentResult criarPix(String reservaId, BigDecimal valor) {
        ObjectNode corpo = json.createObjectNode();
        corpo.put("transaction_amount", valor.setScale(2, java.math.RoundingMode.HALF_UP));
        corpo.put("payment_method_id", "pix");
        corpo.put("description", "Imperial Palace — reserva " + reservaId);
        corpo.put("external_reference", reservaId);
        corpo.put("date_of_expiration", OffsetDateTime.now(ZoneId.of("America/Sao_Paulo"))
                .plusMinutes(30).toString());
        ObjectNode pagador = corpo.putObject("payer");
        pagador.put("email", "hospede@imperialpalace.com");
        return enviar("/v1/payments", corpo, idempotencyKey(reservaId, valor, "pix"));
    }

    @Override
    public PagamentoExterno consultarPagamento(String pagamentoExternoId) {
        if (pagamentoExternoId == null || pagamentoExternoId.isBlank()) {
            return new PagamentoExterno("DESCONHECIDO", null, null);
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(API + "/v1/payments/" + pagamentoExternoId))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + accessToken)
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return new PagamentoExterno("DESCONHECIDO", null, null);
            JsonNode no = json.readTree(resp.body());
            String status = no.path("status").asText("");
            // Normaliza para o vocabulário interno (RECEIVED/CONFIRMED = pago).
            String normalizado = "approved".equals(status) ? "RECEIVED" : status.toUpperCase();
            BigDecimal valor = no.hasNonNull("transaction_amount")
                    ? no.path("transaction_amount").decimalValue() : null;
            return new PagamentoExterno(normalizado,
                    no.path("external_reference").asText(null), valor);
        } catch (Exception e) {
            return new PagamentoExterno("DESCONHECIDO", null, null);
        }
    }

    private PaymentResult enviar(String caminho, ObjectNode corpo, String idempotencyKey) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(API + caminho))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .header("X-Idempotency-Key", idempotencyKey)
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corpo)))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            JsonNode no = resp.body() == null || resp.body().isBlank()
                    ? json.createObjectNode() : json.readTree(resp.body());
            String status = no.path("status").asText("");
            String id = no.path("id").asText("");
            if (resp.statusCode() == 201 && "approved".equals(status)) {
                return PaymentResult.aprovadoExterno("MP-" + id, id, null, null);
            }
            if (resp.statusCode() == 201 && ("pending".equals(status) || "in_process".equals(status))) {
                String qr = no.path("point_of_interaction").path("transaction_data")
                        .path("qr_code").asText(null);
                return new PaymentResult(true, "PIX gerado. Aguardando pagamento.", null,
                        qr, null, id.isBlank() ? null : id, null, null);
            }
            return PaymentResult.recusado("Pagamento recusado pelo Mercado Pago.");
        } catch (Exception e) {
            return PaymentResult.recusado("Falha ao falar com o Mercado Pago. Tente de novo.");
        }
    }

    /**
     * Valida a assinatura do webhook do Mercado Pago (x-signature:
     * "ts=...,v1=..."), HMAC-SHA256 do manifesto
     * "id:<data.id>;request-id:<x-request-id>;ts:<ts>;" com o segredo
     * configurado no painel do MP. Comparação em tempo constante.
     */
    public static boolean assinaturaValida(String segredo, String xSignature,
                                           String xRequestId, String dataId) {
        if (segredo == null || segredo.isBlank() || xSignature == null
                || xRequestId == null || dataId == null) {
            return false;
        }
        String ts = null;
        String v1 = null;
        for (String parte : xSignature.split(",")) {
            String[] kv = parte.trim().split("=", 2);
            if (kv.length == 2 && "ts".equals(kv[0])) ts = kv[1];
            if (kv.length == 2 && "v1".equals(kv[0])) v1 = kv[1];
        }
        if (ts == null || v1 == null) return false;
        String manifesto = "id:" + dataId.toLowerCase() + ";request-id:" + xRequestId + ";ts:" + ts + ";";
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String esperado = HexFormat.of().formatHex(mac.doFinal(manifesto.getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(esperado.getBytes(StandardCharsets.UTF_8),
                    v1.toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }
}
