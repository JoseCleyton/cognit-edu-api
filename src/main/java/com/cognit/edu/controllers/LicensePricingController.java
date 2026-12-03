package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import com.cognit.edu.domain.dto.LicensePricingDtos.UpdateLicensePricing;
import com.cognit.edu.service.LicensePricingService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class LicensePricingController {

    private final LicensePricingService service;

    public LicensePricingController(LicensePricingService service) {
        this.service = service;
    }

    @GetMapping("/api/license-pricing")
    public LicensePricing publicPricing() {
        return service.get();
    }

    @GetMapping("/api/admin/licenses/pricing")
    @PreAuthorize("hasRole('MASTER_ADMIN')")
    public LicensePricing adminPricing() {
        return service.get();
    }

    @PutMapping("/api/admin/licenses/pricing")
    @PreAuthorize("hasRole('MASTER_ADMIN')")
    public LicensePricing update(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateLicensePricing request) {
        try {
            return service.update(request, UUID.fromString(jwt.getSubject()));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid administrator identity");
        }
    }
}
