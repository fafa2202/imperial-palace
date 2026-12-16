package com.imperialpalace.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Provedor REAL (Asaas, API v3) — PIX e cartão de crédito.
 *
 * Ativação (nunca cole a chave no código):
 *   PAYMENT_PROVIDER=asaas ASAAS_API_KEY=<chave> ASAAS_SANDBOX=true|false
 * Sem ASAAS_API_KEY, o PaymentConfig volta para o modo demonstração.
 *
 * Fluxo:
 * - PIX: cria o cliente (reutiliza o id guardado na conta, quando há),
 *   cria a cobrança (billingType PIX, vencimento hoje) e busca o QR Code
 *   real (payload copia-e-cola + imagem base64). A confirmação vem por
 *   polling (GET /v3/payments/{id} → RECEIVED/CONFIRMED) ou pelo webhook
 *   POST /api/asaas/webhook. O cancelamento automático de 30 min do site
 *   continua valendo — e cancela a cobrança no Asaas (best-effort).
 * - Cartão: os dados vão direto na criação da cobrança (creditCard +
 *   creditCardHolderInfo) — o Asaas não tem tokenização no navegador, então
 *   o número passa pelo nosso servidor e vive só na memória da requisição.
 *   Parcelas 1–12x com installmentCount + totalValue. Cartão recusado → a
 *   API devolve HTTP 400 e a cobrança não é persistida (o site mantém o
 *   fluxo atual: 402 → CHECKIN_BLOQUEADO + "Pagar novamente"). Quando a
 *   cobrança é aprovada, a resposta pode trazer creditCardToken — guardado
 *   junto com o cartão salvo para pagar depois sem digitar o número.
 * - Cartão salvo: cobra com o token guardado (creditCardToken), sem os
 *   dados do cartão.
 *
 * Limites honestos (ver docs.asaas.com): a tokenização direta em produção
 * precisa ser habilitada para a conta (pedir ao suporte do Asaas); sem ela,
 * só o sandbox aceita processar o cartão pela API. O `remoteIp` deve ser o
 * IP do dispositivo do pagador (o controller passa o X-Forwarded-For).
 * Para parcelar, a referência de parcelas usa value = valor de cada parcela
 * e totalValue = total — confirmar no sandbox quando a chave chegar.
 *
 * O transporte HTTP é um seam injetável (ver Transporte): os testes usam um
 * fake em memória — o sandbox desta máquina intercepta o TCP que sai da JVM
 * ("Other TCP connections is turned off"), então um servidor Asaas simulado
 * de verdade não é alcançável daqui, nem em localhost. A verificação ao vivo
 * contra o sandbox real depende da chave de sandbox (ainda não fornecida).
 *
 * Documentação oficial: docs.asaas.com (API v3). Conector documentado em
 * ~/workspace/custom-connectors/custom.asaas/CONNECTOR.md.
 */
public class AsaasPaymentProvider implements PaymentProvider {

    public static final String BASE_PRODUCAO = "https://api.asaas.com/v3";
    public static final String BASE_SANDBOX = "https://api-sandbox.asaas.com/v3";

    /**
     * Transporte HTTP (uma chamada à API v3). A implementação real usa o
     * HttpClient do JDK; os testes injetam um fake em memória.
     */
    public interface Transporte {
        record Resposta(int status, String corpo) {}

        Resposta enviar(String apiKey, String metodo, String url,
                        String corpoJson, int timeoutSegundos) throws Exception;
    }

    /** Transporte real: HttpClient do JDK, header access_token (API v3). */
    public static class HttpClientTransporte implements Transporte {
        private final HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10)).build();

        @Override
        public Resposta enviar(String apiKey, String metodo, String url,
                               String corpoJson, int timeoutSegundos) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSegundos))
                    .header("access_token", apiKey)
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "ImperialPalace/1.0");
            HttpRequest req = switch (metodo) {
                case "POST" -> builder.POST(HttpRequest.BodyPublishers.ofString(
                        corpoJson == null ? "{}" : corpoJson)).build();
                case "DELETE" -> builder.DELETE().build();
                default -> builder.GET().build();
            };
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            return new Resposta(resp.statusCode(), resp.body() == null ? "" : resp.body());
        }
    }

    private final String apiKey;
    private final String baseUrl;
    private final Transporte transporte;
    private final ObjectMapper json = new ObjectMapper();

    public AsaasPaymentProvider(String apiKey, boolean sandbox, String baseUrlOverride) {
        this(apiKey, baseUrlDe(sandbox, baseUrlOverride), new HttpClientTransporte());
    }

    /** Construtor para os testes (transporte fake em memória). */
    AsaasPaymentProvider(String apiKey, String baseUrl, Transporte transporte) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "ASAAS_API_KEY não configurada. Defina a variável de ambiente "
                    + "ASAAS_API_KEY com a chave da API do Asaas (nunca cole no código).");
        }
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.transporte = transporte;
    }

    private static String baseUrlDe(boolean sandbox, String baseUrlOverride) {
        if (baseUrlOverride != null && !baseUrlOverride.isBlank()) {
            return baseUrlOverride.replaceAll("/+$", "");
        }
        return sandbox ? BASE_SANDBOX : BASE_PRODUCAO;
    }

    /** Só para os testes. */
    public String baseUrl() {
        return baseUrl;
    }

    @Override
    public String nome() {
        return "ASAAS";
    }

    @Override
    public PaymentResult criarPix(String reservaId, BigDecimal valor) {
        return criarPix(reservaId, valor, null);
    }

    @Override
    public PaymentResult criarPix(String reservaId, BigDecimal valor, Pagador pagador) {
        try {
            String clienteId = criarCliente(pagador);
            ObjectNode corpo = json.createObjectNode();
            corpo.put("customer", clienteId);
            corpo.put("billingType", "PIX");
            corpo.put("value", valor.setScale(2, RoundingMode.HALF_UP));
            corpo.put("dueDate", LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString());
            corpo.put("description", "Imperial Palace — reserva " + reservaId);
            corpo.put("externalReference", reservaId);
            JsonNode cobranca = post("/payments", corpo, 15);
            String payId = cobranca.path("id").asText(null);
            if (payId == null || payId.isBlank()) {
                return PaymentResult.recusado("Asaas não devolveu o id da cobrança PIX.");
            }
            try {
                JsonNode qr = get("/payments/" + payId + "/pixQrCode", 15);
                String payload = qr.path("payload").asText(null);
                if (payload == null || payload.isBlank()) {
                    cancelarPagamento(payId);
                    return PaymentResult.recusado("Asaas criou a cobrança PIX, mas não devolveu o QR Code.");
                }
                return PaymentResult.pix(payload, qr.path("encodedImage").asText(null), payId, clienteId);
            } catch (AsaasException e) {
                cancelarPagamento(payId);
                return PaymentResult.recusado("Não consegui gerar o QR Code do PIX no Asaas: " + e.getMessage());
            }
        } catch (AsaasException e) {
            return PaymentResult.recusado("Não consegui criar o PIX no Asaas: " + e.getMessage());
        }
    }

    /**
     * Só os últimos 4 dígitos não bastam para o Asaas — ele precisa do
     * número completo (ou do token do cartão salvo). O serviço nunca chama
     * este método no modo Asaas; ele existe só para cumprir a interface e
     * recusa com uma mensagem clara em vez de falhar em silêncio.
     */
    @Override
    public PaymentResult cobrarCartao(String reservaId, BigDecimal valor, String ultimos4, int parcelas) {
        return PaymentResult.recusado(
                "O Asaas precisa do número completo do cartão — digite o número para pagar.");
    }

    @Override
    public PaymentResult cobrarCartaoDados(String reservaId, BigDecimal valor,
                                           CartaoDados cartao, Pagador pagador, int parcelas) {
        try {
            String clienteId = criarCliente(pagador);
            ObjectNode corpo = corpoCartao(reservaId, valor, clienteId, pagador, parcelas);
            ObjectNode cc = corpo.putObject("creditCard");
            cc.put("holderName", cartao.titular());
            cc.put("number", cartao.digitos());
            cc.put("expiryMonth", cartao.mesValidade());
            cc.put("expiryYear", cartao.anoValidade());
            cc.put("ccv", cartao.cvv() == null ? "" : cartao.cvv().replaceAll("\\D", ""));
            ObjectNode titular = corpo.putObject("creditCardHolderInfo");
            titular.put("name", cartao.titular());
            if (pagador != null && pagador.email() != null && !pagador.email().isBlank()) {
                titular.put("email", pagador.email());
            }
            if (pagador != null && pagador.documento() != null && !pagador.documento().isBlank()) {
                titular.put("cpfCnpj", pagador.documento().replaceAll("\\D", ""));
            }
            if (pagador != null && pagador.telefone() != null && !pagador.telefone().isBlank()) {
                titular.put("phone", pagador.telefone().replaceAll("\\D", ""));
            }
            return cobrarCartaoApi(corpo, clienteId);
        } catch (AsaasException e) {
            return PaymentResult.recusado("Não consegui cobrar o cartão no Asaas: " + e.getMessage());
        }
    }

    @Override
    public PaymentResult cobrarCartaoToken(String reservaId, BigDecimal valor,
                                           String token, Pagador pagador, int parcelas) {
        try {
            String clienteId = criarCliente(pagador);
            ObjectNode corpo = corpoCartao(reservaId, valor, clienteId, pagador, parcelas);
            corpo.put("creditCardToken", token);
            return cobrarCartaoApi(corpo, clienteId);
        } catch (AsaasException e) {
            return PaymentResult.recusado("Não consegui cobrar o cartão salvo no Asaas: " + e.getMessage());
        }
    }

    /** Corpo comum da cobrança de cartão (com ou sem os dados do cartão). */
    private ObjectNode corpoCartao(String reservaId, BigDecimal valor, String clienteId,
                                   Pagador pagador, int parcelas) {
        ObjectNode corpo = json.createObjectNode();
        corpo.put("customer", clienteId);
        corpo.put("billingType", "CREDIT_CARD");
        int parc = Math.max(1, parcelas);
        if (parc > 1) {
            // Referência de parcelas do Asaas: value = valor de cada parcela,
            // totalValue = total, installmentCount = nº de parcelas.
            BigDecimal parcela = valor.divide(BigDecimal.valueOf(parc), 2, RoundingMode.HALF_UP);
            corpo.put("value", parcela);
            corpo.put("totalValue", valor.setScale(2, RoundingMode.HALF_UP));
            corpo.put("installmentCount", parc);
        } else {
            corpo.put("value", valor.setScale(2, RoundingMode.HALF_UP));
        }
        corpo.put("dueDate", LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString());
        corpo.put("description", "Imperial Palace — reserva " + reservaId);
        corpo.put("externalReference", reservaId);
        if (pagador != null && pagador.remoteIp() != null && !pagador.remoteIp().isBlank()) {
            corpo.put("remoteIp", pagador.remoteIp());
        }
        return corpo;
    }

    /** Envia a cobrança de cartão e interpreta a resposta (aprovada ou 400). */
    private PaymentResult cobrarCartaoApi(ObjectNode corpo, String clienteId) {
        try {
            JsonNode resp = post("/payments", corpo, 60);
            String status = resp.path("status").asText("");
            String payId = resp.path("id").asText("");
            if ("CONFIRMED".equals(status) || "RECEIVED".equals(status)) {
                String token = resp.path("creditCardToken").asText(null);
                return PaymentResult.aprovadoExterno("ASAAS-" + payId, payId, clienteId, token);
            }
            return PaymentResult.recusado("Cartão não autorizado pelo Asaas (status " + status + ").");
        } catch (AsaasException e) {
            return PaymentResult.recusado(e.getMessage());
        }
    }

    @Override
    public PagamentoExterno consultarPagamento(String pagamentoExternoId) {
        if (pagamentoExternoId == null || pagamentoExternoId.isBlank()) {
            return new PagamentoExterno("DESCONHECIDO", null, null);
        }
        try {
            JsonNode resp = get("/payments/" + pagamentoExternoId, 15);
            BigDecimal valor = resp.hasNonNull("value")
                    ? resp.path("value").decimalValue() : null;
            // Cobrança parcelada: o total é totalValue quando presente.
            if (resp.hasNonNull("totalValue")) valor = resp.path("totalValue").decimalValue();
            return new PagamentoExterno(resp.path("status").asText("DESCONHECIDO"),
                    resp.path("externalReference").asText(null), valor);
        } catch (Exception e) {
            return new PagamentoExterno("DESCONHECIDO", null, null);
        }
    }

    @Override
    public void cancelarPagamento(String pagamentoExternoId) {
        if (pagamentoExternoId == null || pagamentoExternoId.isBlank()) return;
        try {
            delete("/payments/" + pagamentoExternoId);
        } catch (Exception ignored) {
            // Best-effort: o cancelamento da reserva não pode falhar por isso.
        }
    }

    /**
     * Reembolso (total ou parcial) de uma cobrança paga — API v3
     * POST /payments/{id}/refund. Best-effort: qualquer falha devolve
     * false e quem chamou registra o valor como "a reembolsar".
     */
    @Override
    public boolean reembolsar(String pagamentoExternoId, BigDecimal valor) {
        if (pagamentoExternoId == null || pagamentoExternoId.isBlank()
                || valor == null || valor.signum() <= 0) return false;
        try {
            ObjectNode corpo = json.createObjectNode();
            corpo.put("value", valor.setScale(2, java.math.RoundingMode.HALF_UP).doubleValue());
            JsonNode resp = post("/payments/" + pagamentoExternoId + "/refund", corpo, 30);
            String status = resp.path("status").asText("");
            return "REFUNDED".equals(status) || "PARTIALLY_REFUNDED".equals(status);
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Cria o cliente no Asaas (ou reutiliza o id já guardado na conta).
     * O Asaas aceita clientes duplicados — guardar o id evita criar um
     * novo a cada pagamento do mesmo hóspede.
     */
    private String criarCliente(Pagador pagador) throws AsaasException {
        if (pagador != null && pagador.clienteExternoId() != null && !pagador.clienteExternoId().isBlank()) {
            return pagador.clienteExternoId();
        }
        // Sem id guardado: procura um cliente já existente com o mesmo
        // e-mail antes de criar outro (o Asaas aceita duplicados — sem
        // esta busca, cada pagamento sem id guardado criava um cliente).
        if (pagador != null && pagador.email() != null && !pagador.email().isBlank()) {
            try {
                JsonNode busca = get("/customers?email="
                        + URLEncoder.encode(pagador.email(), StandardCharsets.UTF_8), 15);
                JsonNode dados = busca.path("data");
                if (dados.isArray() && dados.size() > 0) {
                    String existente = dados.get(0).path("id").asText(null);
                    if (existente != null && !existente.isBlank()) return existente;
                }
            } catch (AsaasException ignorado) {
                // Busca falhou: segue para a criação (melhor cobrar do que travar).
            }
        }
        ObjectNode corpo = json.createObjectNode();
        corpo.put("name", pagador == null || pagador.nome() == null || pagador.nome().isBlank()
                ? "Hóspede Imperial Palace" : pagador.nome());
        if (pagador != null) {
            if (pagador.documento() != null && !pagador.documento().isBlank()) {
                corpo.put("cpfCnpj", pagador.documento().replaceAll("\\D", ""));
            }
            if ("passaporte".equalsIgnoreCase(pagador.documentoTipo())) {
                corpo.put("foreignCustomer", true);
            }
            if (pagador.email() != null && !pagador.email().isBlank()) corpo.put("email", pagador.email());
            if (pagador.telefone() != null && !pagador.telefone().isBlank()) {
                corpo.put("mobilePhone", pagador.telefone().replaceAll("\\D", ""));
            }
            if (pagador.email() != null && !pagador.email().isBlank()) {
                corpo.put("externalReference", pagador.email());
            }
        }
        corpo.put("notificationDisabled", true);
        JsonNode resp = post("/customers", corpo, 15);
        String id = resp.path("id").asText(null);
        if (id == null || id.isBlank()) {
            throw new AsaasException(0, "Asaas não devolveu o id do cliente.");
        }
        return id;
    }

    // ---- HTTP (API v3, header access_token) ----

    private JsonNode post(String caminho, ObjectNode corpo, int timeoutSegundos) throws AsaasException {
        return enviar("POST", caminho, corpo.toString(), timeoutSegundos);
    }

    private JsonNode get(String caminho, int timeoutSegundos) throws AsaasException {
        return enviar("GET", caminho, null, timeoutSegundos);
    }

    private void delete(String caminho) throws AsaasException {
        enviar("DELETE", caminho, null, 15);
    }

    private JsonNode enviar(String metodo, String caminho,
                            String corpoJson, int timeoutSegundos) throws AsaasException {
        try {
            Transporte.Resposta resp = transporte.enviar(
                    apiKey, metodo, baseUrl + caminho, corpoJson, timeoutSegundos);
            String texto = resp.corpo() == null ? "" : resp.corpo();
            if (resp.status() >= 200 && resp.status() < 300) {
                return texto.isBlank() ? json.createObjectNode() : json.readTree(texto);
            }
            throw new AsaasException(resp.status(), extrairErro(texto, resp.status()));
        } catch (AsaasException e) {
            throw e;
        } catch (Exception e) {
            throw new AsaasException(0, "Falha ao falar com o Asaas: " + e.getMessage());
        }
    }

    /** Mensagem legível de um erro do Asaas (errors[0].description, quando há). */
    private String extrairErro(String corpo, int status) {
        try {
            JsonNode no = json.readTree(corpo);
            JsonNode erros = no.path("errors");
            if (erros.isArray() && erros.size() > 0) {
                String desc = erros.get(0).path("description").asText(null);
                if (desc != null && !desc.isBlank()) return desc;
            }
        } catch (Exception ignored) {
            // Cai para a mensagem genérica abaixo.
        }
        // Nunca devolve o corpo cru do provedor para o hóspede.
        return "O provedor de pagamento recusou a operação (HTTP " + status + "). Tente de novo.";
    }

    /** Erro da API Asaas (nunca carrega chave nem número de cartão). */
    static final class AsaasException extends Exception {
        final int status;

        AsaasException(int status, String mensagem) {
            super(mensagem);
            this.status = status;
        }
    }
}
