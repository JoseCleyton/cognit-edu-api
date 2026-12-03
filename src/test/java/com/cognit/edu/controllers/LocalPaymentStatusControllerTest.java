package com.cognit.edu.controllers;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cognit.edu.security.SecurityConfig;
import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.service.LocalCheckoutProService;
import com.cognit.edu.service.PaymentStatusService;
import com.cognit.edu.tenant.LicenseAccessInterceptor;
import com.cognit.edu.tenant.TenantInterceptor;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({LocalPaymentStatusController.class, LocalCheckoutProController.class})
@Import(SecurityConfig.class)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "app.security.jwt.secret=12345678901234567890123456789012",
        "app.security.jwt.issuer=test",
        "app.security.jwt.audience=test",
        "mercado-pago.return-base-url=https://allowed.ngrok-free.dev/"
})
class LocalPaymentStatusControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private PaymentStatusService service;
    @MockitoBean private LocalCheckoutProService checkout;
    @MockitoBean private TenantInterceptor tenantInterceptor;
    @MockitoBean private LicenseAccessInterceptor licenseAccessInterceptor;

    @Test
    void permitsLocalLookupWithRequestId() throws Exception {
        UUID requestId = UUID.randomUUID();
        when(service.get("123", requestId)).thenReturn(new PaymentStatusService.PaymentStatus("123", "pending"));
        mvc.perform(get("/api/pagamentos/123").param("requestId", requestId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("pending"));
        verify(service).get("123", requestId);
        mvc.perform(get("/api/pagamentos/123")).andExpect(status().isBadRequest());
    }

    @Test
    void permitsLocalPreferenceAndConfirmation() throws Exception {
        UUID requestId = UUID.randomUUID();
        when(checkout.create(requestId, BillingPeriod.MONTHLY))
                .thenReturn(new LocalCheckoutProService.PreferenceResult("https://example.com/live", "https://example.com/test"));
        mvc.perform(post("/api/checkout/preferencia").contentType("application/json")
                .content("{\"requestId\":\"" + requestId + "\",\"billingPeriod\":\"MONTHLY\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sandboxInitPoint").value("https://example.com/test"));
        when(service.confirmPreference("123", requestId))
                .thenReturn(new PaymentStatusService.PaymentStatus("123", "approved"));
        mvc.perform(post("/api/pagamentos/123/confirmar").param("requestId", requestId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"));
    }

    @Test
    void allowsLocalAndConfiguredTunnelCorsButRejectsOtherOrigins() throws Exception {
        for (String origin : new String[] {
                "http://localhost:4200",
                "https://allowed.ngrok-free.dev",
                "https://cognit-edu-front.firebaseapp.com"
        }) {
            mvc.perform(options("/api/checkout/preferencia").header("Origin", origin)
                    .header("Access-Control-Request-Method", "POST")
                    .header("Access-Control-Request-Headers", "authorization,content-type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin));
        }
        mvc.perform(options("/api/checkout/preferencia").header("Origin", "https://other.ngrok-free.dev")
                .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}
