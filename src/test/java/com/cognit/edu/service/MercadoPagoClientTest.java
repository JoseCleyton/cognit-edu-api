package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class MercadoPagoClientTest {

    @Test
    void createsPixWithIdempotencyKeyAndReadsQrCode() throws Exception {
        UUID requestId = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> idempotency = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/payments", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            idempotency.set(exchange.getRequestHeaders().getFirst("X-Idempotency-Key"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = """
                    {"id":123,"date_of_expiration":"2026-11-27T12:00:00Z",
                     "point_of_interaction":{"transaction_data":{"qr_code":"pix-code","qr_code_base64":"image"}}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var client = client(server, "test-token");
            var result = client.createPixPayment(requestId, key, "buyer@example.com", 5000);
            assertEquals("123", result.id());
            assertEquals("pix-code", result.qrCodePayload());
            assertEquals("image", result.qrCodeImage());
            assertEquals(Instant.parse("2026-11-27T12:00:00Z"), result.expiresAt());
            assertEquals("Bearer test-token", authorization.get());
            assertEquals(key.toString(), idempotency.get());
            assertTrue(requestBody.get().contains("\"external_reference\":\"" + requestId + "\""));
            assertTrue(requestBody.get().contains("\"payment_method_id\":\"pix\""));
            assertTrue(requestBody.get().contains("\"transaction_amount\":50.00"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void createsAnnualSubscriptionWithTwelveMonthFrequency() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/preapproval", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"id\":\"sub-1\",\"init_point\":\"https://example.com/checkout\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var result = client(server, "test-token").createSubscription(
                    UUID.randomUUID(), "buyer@example.com", BillingPeriod.ANNUAL, 50000, "https://example.com");
            assertEquals("sub-1", result.id());
            assertEquals("https://example.com/checkout", result.url());
            assertTrue(requestBody.get().contains("\"frequency\":12"));
            assertTrue(requestBody.get().contains("\"status\":\"pending\""));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void refusesToCallApiWithoutAccessToken() {
        var client = new MercadoPagoClient("http://127.0.0.1:1", "");
        var exception = assertThrows(ResponseStatusException.class,
                () -> client.createPixPayment(UUID.randomUUID(), UUID.randomUUID(), "buyer@example.com", 5000));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void reportsProviderErrorsWithoutReturningAPayment(CapturedOutput output) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/payments", exchange -> {
            byte[] body = "{\"message\":\"private-provider-detail\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(400, body.length);
            try (var response = exchange.getResponseBody()) {
                response.write(body);
            }
        });
        server.start();
        try {
            var exception = assertThrows(ResponseStatusException.class,
                    () -> client(server, "test-token")
                            .createPixPayment(UUID.randomUUID(), UUID.randomUUID(), "buyer@example.com", 5000));
            assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
            assertTrue(output.getAll().contains("Mercado Pago Pix checkout returned HTTP 400"));
            assertFalse(output.getAll().contains("private-provider-detail"));
            assertFalse(output.getAll().contains("test-token"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retrievesPaymentStatusFromProvider() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/payments/123", exchange -> {
            byte[] body = """
                    {"id":123,"external_reference":"request-1","status":"approved","payment_method_id":"pix",
                     "currency_id":"BRL","transaction_amount":50.00}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var payment = client(server, "test-token").getPayment("123");
            assertEquals("request-1", payment.externalReference());
            assertEquals("approved", payment.status());
            assertEquals("BRL", payment.currency());
            assertEquals(0, new BigDecimal("50.00").compareTo(payment.amount()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retrievesTheStatusOfAnActualSubscriptionPayment() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/authorized_payments/456", exchange -> {
            byte[] body = """
                    {"id":456,"preapproval_id":"sub-1","currency_id":"BRL","transaction_amount":"50.00",
                     "status":"processed","payment":{"id":123,"status":"approved"}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var payment = client(server, "test-token").getSubscriptionPayment("456");
            assertEquals("sub-1", payment.subscriptionId());
            assertEquals("approved", payment.status());
            assertEquals(0, new BigDecimal("50.00").compareTo(payment.amount()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void searchesEveryPageForPaymentsBelongingToSubscription() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/authorized_payments/search", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            String result = query.contains("offset=0")
                    ? "{\"preapproval_id\":\"sub-1\",\"payment\":{\"id\":123}}"
                    : "{\"preapproval_id\":\"sub-1\",\"payment\":{\"id\":456}}";
            byte[] body = ("{\"paging\":{\"total\":2},\"results\":[" + result + "]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            assertEquals(java.util.List.of("123", "456"), client(server, "test-token")
                    .getSubscriptionPaymentIds("sub-1"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsSubscriptionSearchResultsForAnotherSubscription() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/authorized_payments/search", exchange -> {
            byte[] body = """
                    {"paging":{"total":1},"results":[{"preapproval_id":"other","payment":{"id":123}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }

        });
        server.start();
        try {
            assertThrows(IllegalStateException.class,
                    () -> client(server, "test-token").getSubscriptionPaymentIds("sub-1"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void searchesEveryPageForPaymentsWithTheRequestReference() throws Exception {
        UUID requestId = UUID.randomUUID();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/payments/search", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            int id = query.contains("offset=0") ? 123 : 456;
            byte[] body = ("{\"paging\":{\"total\":2},\"results\":[{\"id\":" + id
                    + ",\"external_reference\":\"" + requestId + "\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            assertEquals(java.util.List.of("123", "456"), client(server, "test-token")
                    .getPaymentIdsByReference(requestId));
        } finally {
            server.stop(0);
        }
    }

    private MercadoPagoClient client(HttpServer server, String token) {
        return new MercadoPagoClient("http://127.0.0.1:" + server.getAddress().getPort(), token);
    }
}
