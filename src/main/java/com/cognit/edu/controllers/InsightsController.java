package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.InsightsDtos.InsightsResponse;
import com.cognit.edu.service.InsightsService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/exams/{examId}/insights")
@PreAuthorize("hasRole('PROFESSOR')")
public class InsightsController {

    private final InsightsService service;

    public InsightsController(InsightsService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public InsightsResponse generate(@AuthenticationPrincipal Jwt jwt, @PathVariable("examId") UUID examId) {
        return service.trigger(jwt.getClaimAsString("email"), examId);
    }

    @GetMapping
    public InsightsResponse latest(@AuthenticationPrincipal Jwt jwt, @PathVariable("examId") UUID examId) {
        return service.latest(jwt.getClaimAsString("email"), examId);
    }

    @PutMapping("/validate")
    public InsightsResponse validate(@AuthenticationPrincipal Jwt jwt, @PathVariable("examId") UUID examId) {
        return service.validate(jwt.getClaimAsString("email"), examId);
    }
}
