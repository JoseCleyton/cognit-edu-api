package com.cognit.edu.controllers;

import com.cognit.edu.service.StudentStatusService;
import com.cognit.edu.service.StudentStatusService.ClassStatus;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/teacher/student-status")
@PreAuthorize("hasRole('PROFESSOR')")
public class StudentStatusController {

    private final StudentStatusService service;

    public StudentStatusController(StudentStatusService service) {
        this.service = service;
    }

    @GetMapping
    public ClassStatus status(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam("classId") UUID classId,
            @RequestParam("subjectId") UUID subjectId) {
        return service.status(jwt.getClaimAsString("email"), classId, subjectId);
    }
}
