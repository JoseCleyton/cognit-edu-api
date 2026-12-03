package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateAccessRequest;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateCheckout;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod;
import com.cognit.edu.master.LicenseType;
import com.cognit.edu.config.DatabaseInitializer;
import jakarta.validation.Validation;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class AccessRequestServiceTest {

    @Test
    void requiresPhoneWithDddForNewRequests() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertFalse(validator.validateValue(CreateAccessRequest.class, "phone", "91234-5678").isEmpty());
            assertTrue(validator.validateValue(CreateAccessRequest.class, "phone", "(11) 91234-5678").isEmpty());
            assertTrue(validator.validateValue(CreateAccessRequest.class, "phone", "(11) 3333-4444").isEmpty());
            assertTrue(validator.validateValue(CreateAccessRequest.class, "phone", "+55 (11) 91234-5678").isEmpty());
        }
    }

    @Test
    void rejectsLegacyPhoneWithoutDddBeforeCallingAsaas() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("license_type")).thenReturn("INDIVIDUAL");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getString("phone")).thenReturn("91234-5678");
        when(rs.getString("status")).thenReturn("REQUESTED");
        when(rs.getString("payment_status")).thenReturn("NOT_STARTED");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                org.mockito.ArgumentMatchers.eq(id));
        AsaasCheckoutClient asaas = mock(AsaasCheckoutClient.class);
        AccessRequestService service = new AccessRequestService(jdbc, mock(LicensePricingService.class), asaas,
                mock(PasswordEncoder.class), mock(DatabaseInitializer.class), mock(ApplicationEventPublisher.class),
                "https://example.com", "webhook-secret");

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.createCheckout(id, new CreateCheckout(PaymentMethod.PIX, BillingPeriod.MONTHLY)));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatusCode());
        verifyNoInteractions(asaas);
    }

    @Test
    void storesNormalizedRequestWithoutCreatingAnAccount() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AccessRequestService service = service(jdbc);
        CreateAccessRequest request = new CreateAccessRequest(
                LicenseType.NETWORK, "  Nome  ", " User@Example.com ", "+55 (11) 99999-9999",
                " Rua Teste ", "10", "Sala 2", " Centro ", "01001-000", " Gestor ", "12.345.678/0001-95",
                " Rede Teste ", BillingPeriod.MONTHLY, true);

        var result = service.create(request);

        org.junit.jupiter.api.Assertions.assertNotNull(result.id());
        assertEquals(com.cognit.edu.domain.dto.AccessRequestDtos.AccessRequestStatus.REQUESTED, result.status());
        verify(jdbc).update(anyString(), org.mockito.ArgumentMatchers.eq(result.id()),
                org.mockito.ArgumentMatchers.eq("NETWORK"),
                org.mockito.ArgumentMatchers.eq("MONTHLY"),
                org.mockito.ArgumentMatchers.eq("Nome"), org.mockito.ArgumentMatchers.eq("user@example.com"),
                org.mockito.ArgumentMatchers.eq("+55 (11) 99999-9999"),
                org.mockito.ArgumentMatchers.eq("Rua Teste"), org.mockito.ArgumentMatchers.eq("10"),
                org.mockito.ArgumentMatchers.eq("Sala 2"), org.mockito.ArgumentMatchers.eq("Centro"),
                org.mockito.ArgumentMatchers.eq("01001000"),
                org.mockito.ArgumentMatchers.eq("Gestor"),
                org.mockito.ArgumentMatchers.eq("12345678000195"), org.mockito.ArgumentMatchers.eq("Rede Teste"),
                org.mockito.ArgumentMatchers.any(Timestamp.class),
                org.mockito.ArgumentMatchers.any(Timestamp.class),
                org.mockito.ArgumentMatchers.any(Timestamp.class),
                org.mockito.ArgumentMatchers.eq(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(result.activationToken().getBytes(StandardCharsets.UTF_8)))));
    }

    @Test
    void rejectsInvalidPagination() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AccessRequestService service = service(jdbc);
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> service.list(0, 101));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsInvalidTaxIdBeforePersistingRequest() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AccessRequestService service = service(jdbc);
        CreateAccessRequest request = new CreateAccessRequest(
                LicenseType.INDIVIDUAL, "Nome", "user@example.com", "+55 11 99999-9999",
                "Rua Teste", "10", null, "Centro", "01001-000", "Professor", "000.000.000-00", "Nome",
                BillingPeriod.MONTHLY, true);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> service.create(request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void checksPaymentReferenceCurrencyAndAmountBeforeActivating() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("license_type")).thenReturn("INDIVIDUAL");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getObject("price_cents")).thenReturn(5000L);
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                org.mockito.ArgumentMatchers.eq("123"), org.mockito.ArgumentMatchers.eq("PIX"));
        AccessRequestService service = service(jdbc);

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.confirmMercadoPagoPayment("123", "PIX", UUID.randomUUID().toString(),
                        new BigDecimal("50.00"), "BRL")).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.confirmMercadoPagoPayment("123", "PIX", id.toString(),
                        new BigDecimal("49.99"), "BRL")).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.confirmMercadoPagoPayment("123", "PIX", id.toString(),
                        new BigDecimal("50.00"), "USD")).getStatusCode());
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.never())
                .update(anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
    }

    @Test
    void checkoutProUpdatesPendingButRejectsWrongAmount() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("license_type")).thenReturn("INDIVIDUAL");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getObject("price_cents")).thenReturn(5000L);
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                org.mockito.ArgumentMatchers.eq(id));
        AccessRequestService service = service(jdbc);

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.confirmCheckoutProPayment(id, "123", "approved", new BigDecimal("49.99"), "BRL"))
                .getStatusCode());
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.never())
                .update(anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
        service.confirmCheckoutProPayment(id, "123", "pending", new BigDecimal("50.00"), "BRL");
        verify(jdbc).update(anyString(), org.mockito.ArgumentMatchers.eq("PENDING"), org.mockito.ArgumentMatchers.eq(id));
    }

    @Test
    void approvedCheckoutProPaymentProvisionsAndRecordsPayment() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("license_type")).thenReturn("NETWORK");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getString("applicant_name")).thenReturn("Pessoa");
        when(rs.getString("organization_name")).thenReturn("Rede");
        when(rs.getString("email")).thenReturn("buyer@example.com");
        when(rs.getObject("price_cents")).thenReturn(5000L);
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                org.mockito.ArgumentMatchers.eq(id));
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        AccessRequestService service = new AccessRequestService(jdbc, mock(LicensePricingService.class),
                mock(AsaasCheckoutClient.class), mock(PasswordEncoder.class), mock(DatabaseInitializer.class), events,
                "https://example.com", "");
        service.confirmCheckoutProPayment(id, "123", "approved", new BigDecimal("50.00"), "BRL");
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("mercado_pago_paid_payment_id = ?"),
                org.mockito.ArgumentMatchers.eq("123"), org.mockito.ArgumentMatchers.eq(id));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET status = 'PAID'"),
                org.mockito.ArgumentMatchers.any(Timestamp.class), org.mockito.ArgumentMatchers.any(UUID.class),
                org.mockito.ArgumentMatchers.any(Timestamp.class), org.mockito.ArgumentMatchers.eq(id));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SELECT browser_activation_token_hash"),
                org.mockito.ArgumentMatchers.any(UUID.class), org.mockito.ArgumentMatchers.any(Timestamp.class),
                org.mockito.ArgumentMatchers.eq(id));
        verify(events).publishEvent(org.mockito.ArgumentMatchers.any(ActivationEmailSender.ActivationEmail.class));
    }

    @Test
    void checkoutProDoesNotConfirmADifferentPaymentAfterActivation() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("license_type")).thenReturn("INDIVIDUAL");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getObject("price_cents")).thenReturn(5000L);
        when(rs.getObject("provisioned_user_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(rs.getString("mercado_pago_paid_payment_id")).thenReturn("123");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                org.mockito.ArgumentMatchers.eq(id));
        AccessRequestService service = service(jdbc);
        service.confirmCheckoutProPayment(id, "123", "approved", new BigDecimal("50.00"), "BRL");
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.confirmCheckoutProPayment(id, "456", "approved", new BigDecimal("50.00"), "BRL"))
                .getStatusCode());
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.never())
                .update(anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
    }

    @Test
    void schoolLoginUsesFirstNameAndNormalizedSchoolNameAndResolvesCollisions() throws Exception {
        assertEquals("jose_escola_sao_jose@cognit-edu", provisionSchoolLogin(false));
        assertEquals("jose_escola_sao_jose2@cognit-edu", provisionSchoolLogin(true));
    }

    private String provisionSchoolLogin(boolean collision) throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID id = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("license_type")).thenReturn("SCHOOL");
        when(rs.getString("billing_period")).thenReturn("MONTHLY");
        when(rs.getString("applicant_name")).thenReturn("José da Silva");
        when(rs.getString("organization_name")).thenReturn("Escola São José");
        when(rs.getString("email")).thenReturn("buyer@example.com");
        when(rs.getObject("price_cents")).thenReturn(5000L);
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                org.mockito.ArgumentMatchers.eq(id));
        when(jdbc.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Boolean.class), anyString()))
                .thenReturn(collision, false);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        var service = new AccessRequestService(jdbc, mock(LicensePricingService.class),
                mock(AsaasCheckoutClient.class), mock(PasswordEncoder.class), mock(DatabaseInitializer.class),
                events, "https://example.com", "");
        service.confirmCheckoutProPayment(id, "123", "approved", new BigDecimal("50.00"), "BRL");
        var event = ArgumentCaptor.forClass(ActivationEmailSender.ActivationEmail.class);
        verify(events).publishEvent(event.capture());
        return event.getValue().login();
    }

    @Test
    void activationLoginRequiresAnUnexpiredUnusedToken() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("email")).thenReturn("jose_escola@cognit-edu");
        doAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            assertTrue(sql.contains("t.used_at IS NULL"));
            assertTrue(sql.contains("t.expires_at > now()"));
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), anyString());
        AccessRequestService service = service(jdbc);
        assertEquals("jose_escola@cognit-edu", service.getActivationLogin("valid-token"));
        org.mockito.Mockito.doReturn(List.of()).when(jdbc)
                .query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), anyString());
        assertEquals(HttpStatus.GONE, assertThrows(ResponseStatusException.class,
                () -> service.getActivationLogin("expired-token")).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.getActivationLogin(" ")).getStatusCode());
    }

    @Test
    void activationRequiresAValidTokenAndInvalidatesAllTokensForTheUser() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ResultSet rs = mock(ResultSet.class);
        UUID userId = UUID.randomUUID();
        when(rs.getObject("id", UUID.class)).thenReturn(userId);
        when(rs.getString("email")).thenReturn("person@cognit-edu");
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), anyString());
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                anyString(), org.mockito.ArgumentMatchers.eq(userId))).thenReturn(List.of(1));
        AccessRequestService service = service(jdbc);

        assertEquals("person@cognit-edu", service.setInitialPassword("secret", "a-secure-password"));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET used_at = now() WHERE user_id = ?"),
                org.mockito.ArgumentMatchers.eq(userId));

        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                anyString(), org.mockito.ArgumentMatchers.eq(userId))).thenReturn(List.of());
        assertEquals(HttpStatus.GONE, assertThrows(ResponseStatusException.class,
                () -> service.setInitialPassword("secret", "a-secure-password")).getStatusCode());
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.times(1)).update(
                org.mockito.ArgumentMatchers.contains("SET password_hash = ?"), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(userId));
    }

    @Test
    void unregisteredOrUnpaidBrowserTokenCannotSetPassword() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        assertEquals(HttpStatus.GONE, assertThrows(ResponseStatusException.class,
                () -> service(jdbc).setInitialPassword("not-yet-activated", "a-secure-password")).getStatusCode());
        org.mockito.Mockito.verify(jdbc, org.mockito.Mockito.never())
                .update(anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
    }

    private AccessRequestService service(JdbcTemplate jdbc) {
        return new AccessRequestService(
                jdbc,
                mock(LicensePricingService.class),
                mock(AsaasCheckoutClient.class),
                mock(PasswordEncoder.class),
                mock(DatabaseInitializer.class),
                mock(ApplicationEventPublisher.class),
                "http://localhost:4200",
                "webhook-secret");
    }
}
