package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.resources.payment.Payment;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

class PaymentStatusServiceTest {
    private final UUID requestId = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final MercadoPagoClient mercadoPago = mock(MercadoPagoClient.class);
    private final AccessRequestService requests = mock(AccessRequestService.class);
    private final PaymentClient payments = mock(PaymentClient.class);
    private final PaymentStatusService service =
            new PaymentStatusService(jdbc, mercadoPago, requests, "test-token", payments);

    private void checkout(String id, String method) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("mercado_pago_checkout_id")).thenReturn(id);
        when(rs.getString("payment_method")).thenReturn(method);
        when(rs.getString("status")).thenReturn("PAYMENT_PENDING");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(requestId));
    }

    private Payment payment(String status, String method, String reference) throws Exception {
        Payment payment = mock(Payment.class);
        when(payment.getId()).thenReturn(123L);
        when(payment.getStatus()).thenReturn(status);
        when(payment.getPaymentMethodId()).thenReturn(method);
        when(payment.getExternalReference()).thenReturn(reference);
        when(payment.getCurrencyId()).thenReturn("BRL");
        when(payment.getTransactionAmount()).thenReturn(new BigDecimal("50.00"));
        when(payments.get(eq(123L), any())).thenReturn(payment);
        return payment;
    }

    @Test
    void confirmsApprovedPixUsingProviderData() throws Exception {
        checkout("123", "PIX");
        payment("approved", "pix", requestId.toString());

        assertEquals("approved", service.get("123", requestId).status());
        verify(requests).confirmMercadoPagoPayment("123", "PIX", requestId.toString(),
                new BigDecimal("50.00"), "BRL");
    }

    @Test
    void doesNotConfirmPendingPixOrMismatchedReference() throws Exception {
        checkout("123", "PIX");
        Payment payment = payment("pending", "pix", requestId.toString());
        assertEquals("pending", service.get("123", requestId).status());
        when(payment.getStatus()).thenReturn("approved");
        when(payment.getExternalReference()).thenReturn(UUID.randomUUID().toString());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.get("123", requestId)).getStatusCode());
        verify(requests, never()).confirmMercadoPagoPayment(anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    void confirmsCardOnlyWhenPaymentBelongsToSubscription() throws Exception {
        checkout("subscription-1", "CREDIT_CARD");
        when(mercadoPago.getSubscriptionPaymentIds("subscription-1")).thenReturn(List.of("123"));
        payment("approved", "visa", null);

        service.get("123", requestId);
        verify(requests).confirmMercadoPagoPayment("subscription-1", "CREDIT_CARD", null,
                new BigDecimal("50.00"), "BRL");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.get("456", requestId)).getStatusCode());
    }

    @Test
    void refreshFindsAndConfirmsSubscriptionPayment() throws Exception {
        checkout("subscription-1", "CREDIT_CARD");
        when(mercadoPago.getSubscriptionPaymentIds("subscription-1")).thenReturn(List.of("123"));
        payment("approved", "visa", null);
        service.refresh(requestId);
        verify(requests).confirmMercadoPagoPayment("subscription-1", "CREDIT_CARD", null,
                new BigDecimal("50.00"), "BRL");
        verify(requests).getPublicStatus(requestId);
    }

    @Test
    void refreshConfirmsApprovedCheckoutProPaymentOnlyForMatchingReference() throws Exception {
        checkout(null, "CHECKOUT_PRO");
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("mercado_pago_preference_id")).thenReturn("preference-1");
        when(rs.getString("payment_method")).thenReturn("CHECKOUT_PRO");
        when(rs.getString("status")).thenReturn("PAYMENT_PENDING");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(requestId));
        when(mercadoPago.getPaymentIdsByReference(requestId)).thenReturn(List.of("123"));
        Payment payment = payment("approved", "visa", requestId.toString());

        service.refresh(requestId);
        verify(requests).confirmCheckoutProPayment(requestId, "123", "approved", new BigDecimal("50.00"), "BRL");

        when(payment.getExternalReference()).thenReturn(UUID.randomUUID().toString());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.refresh(requestId)).getStatusCode());
    }

    @Test
    void refreshLeavesPendingPixUnconfirmed() throws Exception {
        checkout("123", "PIX");
        payment("pending", "pix", requestId.toString());
        service.refresh(requestId);
        verify(requests, never()).confirmMercadoPagoPayment(anyString(), anyString(), any(), any(), anyString());
        verify(requests).getPublicStatus(requestId);
    }

    @Test
    void refreshConfirmsApprovedPix() throws Exception {
        checkout("123", "PIX");
        payment("approved", "pix", requestId.toString());
        service.refresh(requestId);
        verify(requests).confirmMercadoPagoPayment("123", "PIX", requestId.toString(),
                new BigDecimal("50.00"), "BRL");
    }

    @Test
    void confirmsPreferencePaymentOnlyWhenReferenceMatches() throws Exception {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(requestId)))
                .thenReturn(List.of(1));
        Payment payment = payment("approved", "visa", requestId.toString());
        assertEquals("approved", service.confirmPreference("123", requestId).status());
        verify(requests).confirmCheckoutProPayment(requestId, "123", "approved", new BigDecimal("50.00"), "BRL");

        when(payment.getExternalReference()).thenReturn(UUID.randomUUID().toString());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.confirmPreference("123", requestId)).getStatusCode());
    }

    @Test
    void rejectsUnknownPreferenceBeforeCallingProvider() throws Exception {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(requestId)))
                .thenReturn(List.of());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.confirmPreference("123", requestId)).getStatusCode());
        verify(payments, never()).get(any(), any());
    }
}
