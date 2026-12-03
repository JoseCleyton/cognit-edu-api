package com.cognit.edu.tenant;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcTenantConfig implements WebMvcConfigurer {

    private final TenantInterceptor tenantInterceptor;
    private final LicenseAccessInterceptor licenseAccessInterceptor;

    public WebMvcTenantConfig(TenantInterceptor tenantInterceptor, LicenseAccessInterceptor licenseAccessInterceptor) {
        this.tenantInterceptor = tenantInterceptor;
        this.licenseAccessInterceptor = licenseAccessInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(tenantInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/auth/**", "/api/network/**", "/api/admin/**", "/api/access-requests",
                        "/api/access-requests/*/checkout", "/api/access-requests/*/status", "/api/access-requests/*/verify-payment",
                        "/api/license-pricing", "/api/webhooks/mercado-pago", "/api/pagamentos/*",
                        "/api/pagamentos/*/confirmar", "/api/checkout/preferencia");
        registry.addInterceptor(licenseAccessInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/auth/**", "/api/admin/**", "/api/access-requests",
                        "/api/access-requests/*/checkout", "/api/access-requests/*/status", "/api/access-requests/*/verify-payment",
                        "/api/billing/asaas/webhook", "/api/license-pricing", "/api/webhooks/mercado-pago",
                        "/api/pagamentos/*", "/api/pagamentos/*/confirmar", "/api/checkout/preferencia");
    }
}
