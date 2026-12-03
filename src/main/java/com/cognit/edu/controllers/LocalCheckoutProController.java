package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.service.LocalCheckoutProService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"local", "cloudrun"})
public class LocalCheckoutProController {
    private final LocalCheckoutProService service;

    public LocalCheckoutProController(LocalCheckoutProService service) {
        this.service = service;
    }

    @PostMapping("/api/checkout/preferencia")
    public LocalCheckoutProService.PreferenceResult create(@Valid @RequestBody CreatePreference request) {
        return service.create(request.requestId(), request.billingPeriod());
    }

    public record CreatePreference(@NotNull UUID requestId, @NotNull BillingPeriod billingPeriod) {}
}
