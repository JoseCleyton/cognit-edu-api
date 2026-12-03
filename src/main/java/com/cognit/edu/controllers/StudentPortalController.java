package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.StudentPortalDtos.StudentPortal;
import com.cognit.edu.domain.dto.StudentPortalDtos.TrailProgress;
import com.cognit.edu.service.StudentPortalService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/me")
@PreAuthorize("hasRole('ALUNO')")
public class StudentPortalController {

    private final StudentPortalService service;

    public StudentPortalController(StudentPortalService service) {
        this.service = service;
    }

    @GetMapping
    public StudentPortal portal(@AuthenticationPrincipal Jwt jwt) {
        return service.portal(jwt.getClaimAsString("email"));
    }

    @PostMapping("/trail/refresh")
    public StudentPortal refresh(@AuthenticationPrincipal Jwt jwt) {
        return service.refresh(jwt.getClaimAsString("email"));
    }

    @PutMapping("/trail/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mark(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID itemId,
                     @RequestBody TrailProgress progress) {
        service.markTrailItem(jwt.getClaimAsString("email"), itemId, progress.done());
    }
}
