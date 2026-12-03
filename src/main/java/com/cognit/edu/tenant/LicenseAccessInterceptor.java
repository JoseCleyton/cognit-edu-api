package com.cognit.edu.tenant;

import com.cognit.edu.service.LicenseAccessService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class LicenseAccessInterceptor implements HandlerInterceptor {

    private static final String ROLES_CLAIM = "roles";
    private final LicenseAccessService licenses;

    public LicenseAccessInterceptor(LicenseAccessService licenses) {
        this.licenses = licenses;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (HttpMethod.OPTIONS.matches(request.getMethod()) || !licenses.isEnforcementEnabled()) {
            return true;
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication) || !authentication.isAuthenticated()) {
            response.sendError(HttpStatus.UNAUTHORIZED.value(), "A validated JWT is required");
            return false;
        }

        Jwt jwt = jwtAuthentication.getToken();
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles != null && roles.contains("MASTER_ADMIN")) {
            return true;
        }

        boolean licensed;
        if (roles != null && roles.contains("GESTOR")) {
            licensed = licenses.hasNetworkAccess(parseUuid(jwt.getClaimAsString("network_id")));
        } else {
            licensed = licenses.hasTenantAccess(jwt.getClaimAsString(TenantInterceptor.TENANT_CLAIM));
        }
        if (!licensed) {
            response.sendError(HttpStatus.FORBIDDEN.value(), "The license is not active");
            return false;
        }
        return true;
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException exception) {
            return null;
        }
    }
}
