package com.cognit.edu.tenant;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class TenantInterceptor implements HandlerInterceptor {

    public static final String TENANT_CLAIM = "tenant_id";
    private static final String ROLES_CLAIM = "roles";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        TenantContext.clear();
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            response.sendError(HttpStatus.UNAUTHORIZED.value(), "A validated JWT is required");
            return false;
        }

        Jwt jwt = jwtAuthentication.getToken();
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles != null && (roles.contains("GESTOR") || roles.contains("MASTER_ADMIN"))) {
            response.sendError(HttpStatus.FORBIDDEN.value(), "This endpoint requires a school tenant");
            return false;
        }

        String tenantId = jwt.getClaimAsString(TENANT_CLAIM);
        if (tenantId == null || tenantId.isBlank()) {
            response.sendError(HttpStatus.FORBIDDEN.value(), "The authenticated user has no school tenant");
            return false;
        }

        try {
            TenantContext.setTenantId(tenantId);
        } catch (IllegalArgumentException exception) {
            response.sendError(HttpStatus.FORBIDDEN.value(), "The authenticated user has an invalid tenant");
            return false;
        }
        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception exception) {
        TenantContext.clear();
    }
}
