package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod;
import com.cognit.edu.master.LicenseType;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class AsaasCheckoutClientTest {

    @Test
    void removesBrazilCountryPrefixFromPhoneSentToAsaas() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> requestBody = new AtomicReference<>();
        server.createContext("/checkouts", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"id\":\"checkout-test\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var client = new AsaasCheckoutClient("http://127.0.0.1:" + server.getAddress().getPort(),
                    "test-key", "https://example.com/checkout?id=");
            client.createCheckout(UUID.randomUUID(), LicenseType.INDIVIDUAL, BillingPeriod.MONTHLY,
                    "Test", "test@example.com", "+55 (11) 91234-5678", "52998224725",
                    new AsaasCheckoutClient.CustomerAddress("Rua Teste", "10", null, "Centro", "01001000"),
                    PaymentMethod.PIX, 5000, "https://example.com");

            assertTrue(requestBody.get().contains("\"phone\":\"11912345678\""));
            assertTrue(requestBody.get().contains("\"mobilePhone\":\"11912345678\""));
        } finally {
            server.stop(0);
        }
    }
}
