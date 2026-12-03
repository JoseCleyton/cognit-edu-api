package com.cognit.edu.controllers;

import com.cognit.edu.service.TeacherRiskMonitorService;
import com.cognit.edu.service.TeacherRiskMonitorService.RiskMonitor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/teacher/risk-monitor")
@PreAuthorize("hasRole('PROFESSOR')")
public class TeacherRiskController {

    private final TeacherRiskMonitorService service;

    public TeacherRiskController(TeacherRiskMonitorService service) {
        this.service = service;
    }

    @GetMapping
    public RiskMonitor monitor(@AuthenticationPrincipal Jwt jwt) {
        return service.monitor(jwt.getClaimAsString("email"));
    }
}
