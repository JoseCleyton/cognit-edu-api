package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateCheckout;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod;
import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

class MercadoPagoCheckoutServiceTest {

    @Test
    void commitsReservationBeforeCreatingPix() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var pricing = mock(LicensePricingService.class);
        var client = mock(MercadoPagoClient.class);
        var manager = mock(PlatformTransactionManager.class);
        var transaction = mock(TransactionStatus.class);
        var rs = mock(ResultSet.class);
        UUID requestId = UUID.randomUUID();
        when(rs.getString("email")).thenReturn("buyer@example.com");
        when(rs.getString("status")).thenReturn("REQUESTED");
        when(rs.getString("payment_status")).thenReturn("NOT_STARTED");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(requestId));
        when(manager.getTransaction(any())).thenReturn(transaction);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(pricing.get()).thenReturn(new LicensePricing(new BigDecimal("50.00"),
                new BigDecimal("500.00"), Instant.now()));
        var expiry = Instant.parse("2030-01-01T12:00:00Z");
        when(client.createPixPayment(eq(requestId), any(UUID.class), eq("buyer@example.com"), eq(5000L)))
                .thenReturn(new MercadoPagoClient.PixPayment("123", "image", "payload", expiry));
        var service = new MercadoPagoCheckoutService(jdbc, pricing, client, manager, "https://example.com", "secret",
                mock(Environment.class));

        var result = service.createCheckout(requestId, new CreateCheckout(PaymentMethod.PIX, BillingPeriod.MONTHLY));

        assertEquals("123", result.checkoutId());
        assertEquals("payload", result.qrCodePayload());
        var order = inOrder(manager, client);
        order.verify(manager).getTransaction(any());
        order.verify(manager).commit(transaction);
        order.verify(client).createPixPayment(eq(requestId), any(UUID.class), eq("buyer@example.com"), eq(5000L));
    }

    @Test
    void refusesToCreateAnotherCheckoutForAnUnresolvedAttempt() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var client = mock(MercadoPagoClient.class);
        var manager = mock(PlatformTransactionManager.class);
        var rs = mock(ResultSet.class);
        UUID requestId = UUID.randomUUID();
        when(rs.getString("status")).thenReturn("PAYMENT_PENDING");
        when(rs.getString("payment_method")).thenReturn("CREDIT_CARD");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getObject("mercado_pago_attempt_id", UUID.class)).thenReturn(UUID.randomUUID());
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(requestId));
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        var service = new MercadoPagoCheckoutService(jdbc, mock(LicensePricingService.class),
                client, manager, "https://example.com", "secret", mock(Environment.class));

        var exception = assertThrows(ResponseStatusException.class,
                () -> service.createCheckout(requestId, new CreateCheckout(PaymentMethod.CREDIT_CARD, BillingPeriod.MONTHLY)));
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        org.mockito.Mockito.verify(client).requireAccessToken();
        org.mockito.Mockito.verify(client, org.mockito.Mockito.never())
                .createSubscription(any(), anyString(), any(), anyLong(), anyString());
    }

    @Test
    void rejectsCheckoutWithoutWebhookSecret() {
        var client = mock(MercadoPagoClient.class);
        var service = new MercadoPagoCheckoutService(mock(JdbcTemplate.class), mock(LicensePricingService.class),
                client, mock(PlatformTransactionManager.class), "https://example.com", "", mock(Environment.class));
        var exception = assertThrows(ResponseStatusException.class,
                () -> service.createCheckout(UUID.randomUUID(), new CreateCheckout(PaymentMethod.PIX, BillingPeriod.MONTHLY)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
        verifyNoInteractions(client);
    }

    @Test
    void localCheckoutDoesNotRequireWebhookSecret() throws Exception {
        var client = mock(MercadoPagoClient.class);
        var environment = mock(Environment.class);
        when(environment.acceptsProfiles(any(org.springframework.core.env.Profiles.class))).thenReturn(true);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        var jdbc = mock(JdbcTemplate.class);
        UUID id = UUID.randomUUID();
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(id)))
                .thenReturn(List.of());
        var service = new MercadoPagoCheckoutService(jdbc, mock(LicensePricingService.class),
                client, manager, "http://localhost:4200", "", environment);

        var exception = assertThrows(ResponseStatusException.class,
                () -> service.createCheckout(id, new CreateCheckout(PaymentMethod.PIX, BillingPeriod.MONTHLY)));
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        org.mockito.Mockito.verify(client).requireAccessToken();
    }
}
