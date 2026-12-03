package com.cognit.edu.controllers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cognit.edu.security.SecurityConfig;
import com.cognit.edu.security.AuthenticationController;
import com.cognit.edu.security.AuthenticationService;
import com.cognit.edu.service.AccessRequestService;
import com.cognit.edu.service.MercadoPagoCheckoutService;
import com.cognit.edu.service.MercadoPagoClient;
import com.cognit.edu.service.MercadoPagoWebhookVerifier;
import com.cognit.edu.service.PaymentStatusService;
import com.cognit.edu.domain.dto.AccessRequestDtos.PublicRequestStatus;
import com.cognit.edu.domain.dto.AccessRequestDtos.AccessRequestStatus;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentStatus;
import java.util.UUID;
import com.cognit.edu.tenant.LicenseAccessInterceptor;
import com.cognit.edu.tenant.TenantInterceptor;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({AccessRequestController.class, MercadoPagoWebhookController.class, AuthenticationController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "app.security.jwt.secret=12345678901234567890123456789012",
        "app.security.jwt.issuer=test",
        "app.security.jwt.audience=test"
})
class AccessRequestErrorSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AccessRequestService service;

    @MockitoBean
    private AuthenticationService authenticationService;

    @MockitoBean
    private MercadoPagoCheckoutService checkoutService;

    @MockitoBean
    private PaymentStatusService paymentStatusService;

    @MockitoBean
    private MercadoPagoClient mercadoPagoClient;

    @MockitoBean
    private MercadoPagoWebhookVerifier mercadoPagoWebhookVerifier;

    @MockitoBean
    private LicenseAccessInterceptor licenseAccessInterceptor;

    @MockitoBean
    private TenantInterceptor tenantInterceptor;

    @Test
    void permitsErrorDispatchButNotDirectAccessToErrorEndpoint() throws Exception {
        mvc.perform(get("/error")).andExpect(status().isUnauthorized());
        mvc.perform(get("/error").with(request -> {
            request.setDispatcherType(DispatcherType.ERROR);
            request.setAttribute("jakarta.servlet.error.status_code", 502);
            return request;
        })).andExpect(status().isBadGateway());
    }

    @Test
    void allowsPublicWebhookThroughSecurity() throws Exception {
        mvc.perform(post("/api/webhooks/mercado-pago?data.id=123")
                .header("x-signature", "signature")
                .header("x-request-id", "request")
                .contentType("application/json")
                .content("{\"type\":\"unrelated\",\"data\":{\"id\":\"123\"}}"))
                .andExpect(status().isOk());
    }

    @Test
    void doesNotAllowLocalPaymentLookupOutsideLocalProfile() throws Exception {
        mvc.perform(get("/api/pagamentos/123")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/pagamentos/123/confirmar")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/checkout/preferencia")).andExpect(status().isUnauthorized());
    }

    @Test
    void statusIsReadOnlyAndVerificationIsAnExplicitPublicAction() throws Exception {
        UUID id = UUID.randomUUID();
        var pending = new PublicRequestStatus(AccessRequestStatus.PAYMENT_PENDING, PaymentStatus.PENDING);
        when(service.getPublicStatus(id)).thenReturn(pending);
        when(paymentStatusService.refresh(id)).thenReturn(pending);
        mvc.perform(get("/api/access-requests/" + id + "/status")).andExpect(status().isOk());
        verifyNoInteractions(paymentStatusService);
        mvc.perform(post("/api/access-requests/" + id + "/verify-payment")).andExpect(status().isOk());
        verify(paymentStatusService).refresh(id);
    }

    @Test
    void browserActivationReturnsLoginAndPreservesLegacyResponse() throws Exception {
        when(service.setInitialPassword("secret", "a-secure-password")).thenReturn("person@cognit-edu");
        String body = "{\"token\":\"secret\",\"password\":\"a-secure-password\"}";
        mvc.perform(post("/api/auth/activate/browser").contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.login").value("person@cognit-edu"));
        mvc.perform(post("/api/auth/activate").contentType("application/json").content(body))
                .andExpect(status().isNoContent());
    }

    @Test
    void activationDetailsRequireTokenAndAreNotCacheable() throws Exception {
        when(service.getActivationLogin("secret")).thenReturn("person_school@cognit-edu");
        mvc.perform(post("/api/auth/activate/details").contentType("application/json")
                .content("{\"token\":\"secret\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.login").value("person_school@cognit-edu"));
        mvc.perform(post("/api/auth/activate/details").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
    }
}
