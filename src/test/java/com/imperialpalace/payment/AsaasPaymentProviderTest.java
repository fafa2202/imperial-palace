package com.imperialpalace.payment;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Provedor Asaas contra um Asaas SIMULADO em memória (transporte fake):
 * - PIX: cria o cliente, a cobrança e devolve o QR Code (payload + imagem);
 * - cliente já conhecido é reutilizado (sem criar outro no Asaas);
 * - cartão aprovado (1x e 3x, com installmentCount + totalValue) e recusado (400);
 * - cobrança por token de cartão salvo;
 * - consulta de status e cancelamento (DELETE);
 * - sem chave, o construtor recusa (nunca chama o Asaas sem credencial).
 *
 * Por que fake em memória e não um servidor HTTP de verdade: o sandbox
 * desta máquina intercepta o TCP que sai da JVM ("Other TCP connections is
 * turned off") — nem um servidor em localhost é alcançável a partir dos
 * testes. O transporte real (HttpClient) é uma casca fina: ele só monta a
 * requisição com o header access_token e devolve status + corpo — a lógica
 * de montar e interpretar cada chamada é toda testada aqui. A verificação
 * ao vivo no sandbox real depende da chave de sandbox, ainda não fornecida.
 */
class AsaasPaymentProviderTest {

    /** Com USE_BIG_DECIMAL_FOR_FLOATS, 1716.00 no JSON continua 1716.00 (e não vira 1716.0). */
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    /** Asaas simulado: responde como a API v3 e registra tudo o que recebeu. */
    private static class FakeAsaas implements AsaasPaymentProvider.Transporte {
        final List<Map<String, String>> requisicoes = new CopyOnWriteArrayList<>();
        final Map<String, String> statusPagamento = new ConcurrentHashMap<>();

        FakeAsaas() {
            statusPagamento.put("pay_pix1", "PENDING");
        }

        @Override
        public Resposta enviar(String apiKey, String metodo, String url,
                               String corpoJson, int timeoutSegundos) {
            String caminho = url.replaceFirst("^https?://[^/]+", "");
            requisicoes.add(Map.of(
                    "metodo", metodo,
                    "caminho", caminho,
                    "apiKey", apiKey == null ? "" : apiKey,
                    "corpo", corpoJson == null ? "" : corpoJson));
            int status = 200;
            String resposta = "{}";
            try {
                if ("POST".equals(metodo) && "/v3/customers".equals(caminho)) {
                    resposta = "{\"id\":\"cus_abc123\",\"name\":\"Hospede Teste\"}";
                } else if ("POST".equals(metodo) && "/v3/payments".equals(caminho)) {
                    JsonNode no = JSON.readTree(corpoJson);
                    String tipo = no.path("billingType").asText("");
                    if ("PIX".equals(tipo)) {
                        resposta = "{\"id\":\"pay_pix1\",\"status\":\"PENDING\"}";
                    } else if ("CREDIT_CARD".equals(tipo)) {
                        if (no.has("creditCardToken")) {
                            resposta = "{\"id\":\"pay_tok1\",\"status\":\"CONFIRMED\"}";
                        } else {
                            String numero = no.path("creditCard").path("number").asText("");
                            if ("4000000000000002".equals(numero)) {
                                status = 400;
                                resposta = "{\"errors\":[{\"code\":\"invalid_credit_card\","
                                        + "\"description\":\"Cartão recusado.\"}]}";
                            } else if ("4111111111111111".equals(numero)) {
                                resposta = "{\"id\":\"pay_card1\",\"status\":\"CONFIRMED\","
                                        + "\"creditCardToken\":\"tok_123\"}";
                            } else {
                                status = 400;
                                resposta = "{\"errors\":[{\"description\":\"Cartão inválido.\"}]}";
                            }
                        }
                    }
                } else if ("GET".equals(metodo) && caminho.endsWith("/pixQrCode")) {
                    resposta = "{\"payload\":\"000201PIXCOPIACOLA\","
                            + "\"encodedImage\":\"iVBORw0KGgo=\","
                            + "\"expirationDate\":\"2026-11-12T10:30:00.000-03:00\"}";
                } else if ("GET".equals(metodo) && caminho.startsWith("/v3/payments/")) {
                    String id = caminho.substring("/v3/payments/".length());
                    String st = statusPagamento.get(id);
                    if (st == null) {
                        status = 404;
                        resposta = "{\"errors\":[{\"description\":\"Cobrança não encontrada.\"}]}";
                    } else {
                        resposta = "{\"id\":\"" + id + "\",\"status\":\"" + st + "\"}";
                    }
                } else if ("DELETE".equals(metodo) && caminho.startsWith("/v3/payments/")) {
                    resposta = "{\"deleted\":true}";
                } else {
                    status = 404;
                    resposta = "{\"errors\":[{\"description\":\"Rota desconhecida no mock.\"}]}";
                }
            } catch (Exception e) {
                status = 500;
                resposta = "{\"errors\":[{\"description\":\"" + e.getMessage() + "\"}]}";
            }
            return new Resposta(status, resposta);
        }

        JsonNode corpoDa(String metodo, String caminho) throws Exception {
            return requisicoes.stream()
                    .filter(r -> metodo.equals(r.get("metodo")) && caminho.equals(r.get("caminho")))
                    .map(r -> {
                        try {
                            return JSON.readTree(r.get("corpo"));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .findFirst().orElseThrow(() -> new AssertionError(
                            "Nenhuma requisição " + metodo + " " + caminho + " chegou ao mock."));
        }
    }

    private FakeAsaas fake;
    private AsaasPaymentProvider provedor;

    private void montar() {
        fake = new FakeAsaas();
        provedor = new AsaasPaymentProvider("test-key", "https://api-sandbox.asaas.com/v3", fake);
    }

    private PaymentProvider.Pagador pagador() {
        return new PaymentProvider.Pagador("Hospede Teste", "11144477735", "cpf",
                "hospede@exemplo.com", "11999998888", null, "127.0.0.1");
    }

    private PaymentProvider.CartaoDados cartao(String numero) {
        return new PaymentProvider.CartaoDados(numero, "Hospede Teste", "12/28", "123");
    }

    @Test
    void pixCriaClienteCobrancaEDevolveQrCode() throws Exception {
        montar();
        PaymentProvider.PaymentResult r =
                provedor.criarPix("reserva-1", new BigDecimal("1716.00"), pagador());
        assertTrue(r.aprovado(), "PIX devia ser criado: " + r.motivo());
        assertEquals("000201PIXCOPIACOLA", r.pixCopiaCola());
        assertEquals("iVBORw0KGgo=", r.pixQrCodeImagem());
        assertEquals("pay_pix1", r.pagamentoExternoId());
        assertEquals("cus_abc123", r.clienteExternoId());
        // A chave de API chega ao transporte de cada chamada.
        assertTrue(fake.requisicoes.stream().allMatch(q -> "test-key".equals(q.get("apiKey"))));
        // Cliente criado com nome, CPF e e-mail do hóspede.
        JsonNode cliente = fake.corpoDa("POST", "/v3/customers");
        assertEquals("Hospede Teste", cliente.path("name").asText());
        assertEquals("11144477735", cliente.path("cpfCnpj").asText());
        assertEquals("hospede@exemplo.com", cliente.path("email").asText());
        // Cobrança PIX com o cliente, o valor e a referência da reserva.
        JsonNode cobranca = fake.corpoDa("POST", "/v3/payments");
        assertEquals("cus_abc123", cobranca.path("customer").asText());
        assertEquals("PIX", cobranca.path("billingType").asText());
        assertEquals(0, new BigDecimal("1716.00").compareTo(cobranca.path("value").decimalValue()));
        assertEquals("reserva-1", cobranca.path("externalReference").asText());
    }

    @Test
    void clienteJaConhecidoNaoECriadoDeNovo() throws Exception {
        montar();
        PaymentProvider.Pagador comCliente = new PaymentProvider.Pagador("Hospede Teste",
                "11144477735", "cpf", "hospede@exemplo.com", "11999998888", "cus_existente", null);
        PaymentProvider.PaymentResult r =
                provedor.criarPix("reserva-2", new BigDecimal("100.00"), comCliente);
        assertTrue(r.aprovado());
        assertEquals(0, fake.requisicoes.stream()
                .filter(q -> "POST".equals(q.get("metodo")) && "/v3/customers".equals(q.get("caminho")))
                .count(), "Com o cliente já guardado, não devia criar outro no Asaas.");
        assertEquals("cus_existente", fake.corpoDa("POST", "/v3/payments").path("customer").asText());
    }

    @Test
    void cartaoAprovadoEm1x() throws Exception {
        montar();
        PaymentProvider.PaymentResult r = provedor.cobrarCartaoDados(
                "reserva-3", new BigDecimal("1716.00"), cartao("4111 1111 1111 1111"), pagador(), 1);
        assertTrue(r.aprovado(), "Cartão 4111 devia aprovar: " + r.motivo());
        assertEquals("tok_123", r.cartaoToken(), "O token devolvido vai para o cartão salvo.");
        JsonNode cobranca = fake.corpoDa("POST", "/v3/payments");
        assertEquals("CREDIT_CARD", cobranca.path("billingType").asText());
        assertEquals(0, new BigDecimal("1716.00").compareTo(cobranca.path("value").decimalValue()));
        assertFalse(cobranca.has("installmentCount"), "1x não tem installmentCount.");
        assertEquals("4111111111111111", cobranca.path("creditCard").path("number").asText());
        assertEquals("Hospede Teste", cobranca.path("creditCard").path("holderName").asText());
        assertEquals(12, cobranca.path("creditCard").path("expiryMonth").asInt());
        assertEquals(2028, cobranca.path("creditCard").path("expiryYear").asInt());
        assertEquals("127.0.0.1", cobranca.path("remoteIp").asText());
    }

    @Test
    void cartaoAprovadoEm3x() throws Exception {
        montar();
        PaymentProvider.PaymentResult r = provedor.cobrarCartaoDados(
                "reserva-4", new BigDecimal("1716.00"), cartao("4111111111111111"), pagador(), 3);
        assertTrue(r.aprovado(), "Cartão 4111 em 3x devia aprovar: " + r.motivo());
        JsonNode cobranca = fake.corpoDa("POST", "/v3/payments");
        assertEquals(3, cobranca.path("installmentCount").asInt());
        assertEquals(0, new BigDecimal("1716.00").compareTo(cobranca.path("totalValue").decimalValue()));
        assertEquals(0, new BigDecimal("572.00").compareTo(cobranca.path("value").decimalValue()),
                "value = valor de cada parcela (1716 / 3).");
    }

    @Test
    void cartaoRecusado400() {
        montar();
        PaymentProvider.PaymentResult r = provedor.cobrarCartaoDados(
                "reserva-5", new BigDecimal("100.00"), cartao("4000000000000002"), pagador(), 1);
        assertFalse(r.aprovado(), "O cartão 0002 devia ser recusado.");
        assertTrue(r.motivo().contains("Cartão recusado"), "Motivo: " + r.motivo());
    }

    @Test
    void cartaoPorTokenSalvo() throws Exception {
        montar();
        PaymentProvider.PaymentResult r = provedor.cobrarCartaoToken(
                "reserva-6", new BigDecimal("500.00"), "tok_123", pagador(), 1);
        assertTrue(r.aprovado(), "Cobrança por token devia aprovar: " + r.motivo());
        JsonNode cobranca = fake.corpoDa("POST", "/v3/payments");
        assertEquals("tok_123", cobranca.path("creditCardToken").asText());
        assertFalse(cobranca.has("creditCard"), "Com token, não manda os dados do cartão.");
    }

    @Test
    void consultarStatusEcancelar() {
        montar();
        assertEquals("PENDING", provedor.consultarStatusPagamento("pay_pix1"));
        fake.statusPagamento.put("pay_pix1", "RECEIVED");
        assertEquals("RECEIVED", provedor.consultarStatusPagamento("pay_pix1"));
        assertEquals("DESCONHECIDO", provedor.consultarStatusPagamento("pay_inexistente"));
        assertEquals("DESCONHECIDO", provedor.consultarStatusPagamento(null));
        provedor.cancelarPagamento("pay_pix1");
        assertTrue(fake.requisicoes.stream().anyMatch(q -> "DELETE".equals(q.get("metodo"))
                && "/v3/payments/pay_pix1".equals(q.get("caminho"))));
    }

    @Test
    void semChaveRecusaConstruir() {
        FakeAsaas f = new FakeAsaas();
        assertThrows(IllegalStateException.class,
                () -> new AsaasPaymentProvider(null, "https://api-sandbox.asaas.com/v3", f));
        assertThrows(IllegalStateException.class,
                () -> new AsaasPaymentProvider("   ", "https://api-sandbox.asaas.com/v3", f));
    }

    @Test
    void cobrarSoComUltimos4Recusa() {
        montar();
        PaymentProvider.PaymentResult r =
                provedor.cobrarCartao("reserva-7", new BigDecimal("100.00"), "1111", 1);
        assertFalse(r.aprovado(), "Só os últimos 4 não bastam para o Asaas.");
        assertTrue(r.motivo().contains("número completo"), "Motivo: " + r.motivo());
    }
}
