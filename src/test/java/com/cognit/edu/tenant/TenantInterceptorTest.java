package com.cognit.edu.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class TenantInterceptorTest {

    private final TenantInterceptor interceptor = new TenantInterceptor();

    @AfterEach
    void clearContexts() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void usesValidatedJwtTenantAndClearsItAfterCompletion() throws Exception {
        authenticate(List.of("PROFESSOR"), "school_north");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/schools");
        request.addHeader("X-Tenant-ID", "school_other");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        assertEquals("school_north", TenantContext.getTenantId());

        interceptor.afterCompletion(request, response, new Object(), null);
        assertNull(TenantContext.getTenantId());
    }

    @Test
    void rejectsNetworkManagerOnSchoolScopedEndpoint() throws Exception {
        authenticate(List.of("GESTOR"), null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/schools");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
        assertNull(TenantContext.getTenantId());
    }

    @Test
    void rejectsReservedTenantSchema() throws Exception {
        authenticate(List.of("PROFESSOR"), "cognitedu_master");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/schools");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
        assertNull(TenantContext.getTenantId());
    }

    private void authenticate(List<String> roles, String tenantId) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject("c8c0c3f6-a5ad-47ab-9f22-39dd04cbe43f")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("roles", roles);
        if (tenantId != null) {
            builder.claim(TenantInterceptor.TENANT_CLAIM, tenantId);
        }
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(builder.build());
        authentication.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
