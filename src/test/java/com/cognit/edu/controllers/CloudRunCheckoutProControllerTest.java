package com.cognit.edu.controllers;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cognit.edu.security.SecurityConfig;
import com.cognit.edu.service.LicensePricingService;
import com.cognit.edu.service.LocalCheckoutProService;
import com.cognit.edu.service.MercadoPagoClient;
import com.cognit.edu.tenant.LicenseAccessInterceptor;
import com.cognit.edu.tenant.TenantInterceptor;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(LocalCheckoutProController.class)
@Import({SecurityConfig.class, LocalCheckoutProService.class})
@ActiveProfiles("cloudrun")
@TestPropertySource(properties = {
        "app.security.jwt.secret=12345678901234567890123456789012",
        "app.security.jwt.issuer=test",
        "app.security.jwt.audience=test",
        "mercado-pago.access-token=test-token",
        "mercado-pago.return-base-url=https://example.com"
})
class CloudRunCheckoutProControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private JdbcTemplate jdbc;
    @MockitoBean private LicensePricingService pricing;
    @MockitoBean private MercadoPagoClient mercadoPago;
    @MockitoBean private PlatformTransactionManager transactionManager;
    @MockitoBean private TenantInterceptor tenantInterceptor;
    @MockitoBean private LicenseAccessInterceptor licenseAccessInterceptor;

    @Test
    void allowsPreferenceAndWiresServiceWithoutAuthentication() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Test provider unavailable"))
                .when(mercadoPago).requireAccessToken();
        mvc.perform(post("/api/checkout/preferencia").contentType("application/json")
                .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"billingPeriod\":\"MONTHLY\"}"))
                .andExpect(status().isServiceUnavailable());
        verify(mercadoPago).requireAccessToken();
    }

    @Test
    void keepsLocalPaymentEndpointsBlocked() throws Exception {
        mvc.perform(get("/api/pagamentos/123")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/pagamentos/123/confirmar")).andExpect(status().isUnauthorized());
    }
}
