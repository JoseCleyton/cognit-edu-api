package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.net.MPRequest;
import com.mercadopago.net.MPResponse;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

class LocalCheckoutProServiceTest {
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void createsLocalPreferenceWithoutWebhookOrAutoReturn(CapturedOutput output) throws Exception {
        assertPreference("http://localhost:4200", "http://localhost:4200/pagamento/retorno", false);
        assertTrue(output.getAll().contains("preference-1"));
        assertTrue(output.getAll().contains("https://example.com/live"));
        assertTrue(output.getAll().contains("https://example.com/sandbox"));
    }

    @Test
    void createsHttpsPreferenceWithAutoReturn() throws Exception {
        assertPreference("https://checkout.example.com/", "https://checkout.example.com/pagamento/retorno", true);
    }

    private void assertPreference(String baseUrl, String callback, boolean autoReturn) throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var pricing = mock(LicensePricingService.class);
        var mercadoPago = mock(MercadoPagoClient.class);
        var manager = mock(PlatformTransactionManager.class);
        AtomicReference<MPRequest> sent = new AtomicReference<>();
        var preferences = new PreferenceClient(request -> {
            sent.set(request);
            return new MPResponse(201, Map.of(), """
                    {"id":"preference-1","init_point":"https://example.com/live",
                     "sandbox_init_point":"https://example.com/sandbox"}
                    """);
        });
        var rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getString("email")).thenReturn("buyer@example.com");
        when(rs.getString("status")).thenReturn("REQUESTED");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(id));
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(pricing.get()).thenReturn(new LicensePricing(new BigDecimal("50.00"),
                new BigDecimal("500.00"), Instant.now()));
        var service = new LocalCheckoutProService(jdbc, pricing, mercadoPago, manager, "test-token", baseUrl, preferences);

        var result = service.create(id, BillingPeriod.MONTHLY);

        assertEquals("https://example.com/live", result.initPoint());
        assertEquals("https://example.com/sandbox", result.sandboxInitPoint());
        var request = sent.get();
        assertEquals("test-token", request.getAccessToken());
        var json = request.getPayload();
        assertEquals(id.toString(), json.get("external_reference").getAsString());
        assertEquals(new BigDecimal("50.00"), json.getAsJsonArray("items").get(0)
                .getAsJsonObject().get("unit_price").getAsBigDecimal());
        var backUrls = json.getAsJsonObject("back_urls");
        for (String key : List.of("success", "pending", "failure")) {
            assertEquals(callback, backUrls.get(key).getAsString());
        }
        if (autoReturn) {
            assertEquals("approved", json.get("auto_return").getAsString());
        } else {
            assertFalse(json.has("auto_return"));
        }
        assertFalse(json.has("notification_url"));
        assertTrue(request.getHeaders().containsKey("X-Idempotency-Key"));
    }

    @Test
    void refusesToReplaceAnUnresolvedAttempt() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var manager = mock(PlatformTransactionManager.class);
        var preferences = mock(PreferenceClient.class);
        var rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getString("payment_method")).thenReturn("CHECKOUT_PRO");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getObject("mercado_pago_attempt_id", UUID.class)).thenReturn(UUID.randomUUID());
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(id));
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        var service = new LocalCheckoutProService(jdbc, mock(LicensePricingService.class),
                mock(MercadoPagoClient.class), manager, "test-token", "http://localhost:4200", preferences);
        var error = assertThrows(ResponseStatusException.class, () -> service.create(id, BillingPeriod.MONTHLY));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(preferences, never()).create(any(), any());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logsFullProviderResponseOnPreferenceFailure(CapturedOutput output) throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var pricing = mock(LicensePricingService.class);
        var manager = mock(PlatformTransactionManager.class);
        var preferences = mock(PreferenceClient.class);
        var rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getString("email")).thenReturn("buyer@example.com");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(id));
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(pricing.get()).thenReturn(new LicensePricing(new BigDecimal("50.00"),
                new BigDecimal("500.00"), Instant.now()));
        when(preferences.create(any(), any())).thenThrow(new MPApiException("failure",
                new MPResponse(400, Map.of(), "{\"message\":\"example diagnostic\"}")));
        var service = new LocalCheckoutProService(jdbc, pricing, mock(MercadoPagoClient.class), manager,
                "test-token", "http://localhost:4200", preferences);
        var error = assertThrows(ResponseStatusException.class, () -> service.create(id, BillingPeriod.MONTHLY));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        assertTrue(output.getAll().contains("{\"message\":\"example diagnostic\"}"));
    }
}
