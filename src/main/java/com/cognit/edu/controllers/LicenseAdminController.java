package com.cognit.edu.controllers;

import com.cognit.edu.service.LicenseService;
import com.cognit.edu.service.LicenseService.LicensePage;
import com.cognit.edu.service.LicenseService.LicenseSummary;
import com.cognit.edu.service.LicenseService.UpdateLicenseRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/licenses")
@PreAuthorize("hasRole('MASTER_ADMIN')")
public class LicenseAdminController {

    private final LicenseService service;

    public LicenseAdminController(LicenseService service) {
        this.service = service;
    }

    @GetMapping
    public LicensePage list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "25") int size) {
        return service.list(page, size);
    }

    @PutMapping("/{id}")
    public LicenseSummary update(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateLicenseRequest request) {
        try {
            return service.update(id, request, UUID.fromString(jwt.getSubject()));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid administrator identity");
        }
    }
}
