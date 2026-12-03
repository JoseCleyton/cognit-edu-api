package com.cognit.edu.controllers;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cognit.edu.service.AccessRequestService;
import com.cognit.edu.service.MercadoPagoClient;
import com.cognit.edu.service.MercadoPagoWebhookVerifier;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class MercadoPagoWebhookControllerTest {

    @Test
    void confirmsOnlyAnApprovedPixRetrievedFromMercadoPago() {
        var verifier = mock(MercadoPagoWebhookVerifier.class);
        var client = mock(MercadoPagoClient.class);
        var service = mock(AccessRequestService.class);
        var controller = new MercadoPagoWebhookController(verifier, client, service);
        var amount = new BigDecimal("50.00");
        when(client.getPayment("123")).thenReturn(
                new MercadoPagoClient.Payment("123", "request", "approved", "pix", "BRL", amount));

        controller.receive("signature", "request-id", "123", Map.of("type", "payment", "data", Map.of("id", "123")));

        verify(verifier).verify("signature", "request-id", "123");
        verify(service).confirmMercadoPagoPayment("123", "PIX", "request", amount, "BRL");
    }

    @Test
    void doesNotActivatePendingOrUnrelatedCardPayments() {
        var client = mock(MercadoPagoClient.class);
        var service = mock(AccessRequestService.class);
        var controller = new MercadoPagoWebhookController(mock(MercadoPagoWebhookVerifier.class), client, service);
        when(client.getPayment("123")).thenReturn(
                new MercadoPagoClient.Payment("123", "request", "pending", "pix", "BRL", BigDecimal.TEN),
                new MercadoPagoClient.Payment("123", "request", "approved", "visa", "BRL", BigDecimal.TEN));
        var event = Map.<String, Object>of("type", "payment", "data", Map.of("id", "123"));

        controller.receive("signature", "request-id", "123", event);
        controller.receive("signature", "request-id", "123", event);
        verifyNoInteractions(service);
    }

    @Test
    void rejectsResourceIdMismatchBeforeFetchingProviderData() {
        var client = mock(MercadoPagoClient.class);
        var service = mock(AccessRequestService.class);
        var controller = new MercadoPagoWebhookController(mock(MercadoPagoWebhookVerifier.class), client, service);

        assertThrows(ResponseStatusException.class, () -> controller.receive(
                "signature", "request-id", "123", Map.of("type", "payment", "data", Map.of("id", "456"))));
        verifyNoInteractions(client, service);
    }

    @Test
    void confirmsApprovedSubscriptionPaymentNotSubscriptionAuthorization() {
        var client = mock(MercadoPagoClient.class);
        var service = mock(AccessRequestService.class);
        var controller = new MercadoPagoWebhookController(mock(MercadoPagoWebhookVerifier.class), client, service);
        var amount = new BigDecimal("500.00");
        when(client.getSubscriptionPayment("456")).thenReturn(
                new MercadoPagoClient.SubscriptionPayment("456", "sub-1", "approved", "BRL", amount));

        controller.receive("signature", "request-id", "456",
                Map.of("type", "subscription_authorized_payment", "data", Map.of("id", "456")));

        verify(service).confirmMercadoPagoPayment("sub-1", "CREDIT_CARD", null, amount, "BRL");
    }
}
