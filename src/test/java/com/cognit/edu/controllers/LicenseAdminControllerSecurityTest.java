package com.cognit.edu.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cognit.edu.service.LicenseService;
import com.cognit.edu.service.LicenseService.LicensePage;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class LicenseAdminControllerSecurityTest {

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void onlyPlatformAdministratorCanListLicenses() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            LicenseService service = context.getBean(LicenseService.class);
            LicenseAdminController controller = context.getBean(LicenseAdminController.class);
            authenticate("ROLE_GESTOR");
            assertThrows(AccessDeniedException.class, () -> controller.list(0, 25));
            authenticate("ROLE_SECRETARIO");
            assertThrows(AccessDeniedException.class, () -> controller.list(0, 25));
            authenticate("ROLE_PROFESSOR");
            assertThrows(AccessDeniedException.class, () -> controller.list(0, 25));
            authenticate("ROLE_ALUNO");
            assertThrows(AccessDeniedException.class, () -> controller.list(0, 25));
            authenticate("ROLE_MASTER_ADMINISTRATOR");
            assertThrows(AccessDeniedException.class, () -> controller.list(0, 25));
            verifyNoInteractions(service);

            LicensePage page = new LicensePage(List.of(), 0, 25, false);
            when(service.list(0, 25)).thenReturn(page);
            authenticate("ROLE_MASTER_ADMIN");
            assertEquals(page, controller.list(0, 25));
        }
    }

    private void authenticate(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("user", "credentials",
                        List.of(new SimpleGrantedAuthority(role))));
    }

    @Configuration
    @EnableMethodSecurity
    static class Config {

        @Bean
        LicenseService licenseService() {
            return mock(LicenseService.class);
        }

        @Bean
        LicenseAdminController licenseAdminController(LicenseService service) {
            return new LicenseAdminController(service);
        }
    }
}
