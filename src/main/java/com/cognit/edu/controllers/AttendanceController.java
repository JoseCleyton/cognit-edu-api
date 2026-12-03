package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.AttendanceDtos.AttendanceSheet;
import com.cognit.edu.domain.dto.AttendanceDtos.MyClassesResponse;
import com.cognit.edu.domain.dto.AttendanceDtos.SaveAttendanceRequest;
import com.cognit.edu.service.AttendanceService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/attendance")
@PreAuthorize("hasRole('PROFESSOR')")
public class AttendanceController {

    private final AttendanceService service;

    public AttendanceController(AttendanceService service) {
        this.service = service;
    }

    @GetMapping("/my-classes")
    public MyClassesResponse myClasses(@AuthenticationPrincipal Jwt jwt) {
        return service.myClasses(jwt.getClaimAsString("email"));
    }

    @GetMapping
    public AttendanceSheet sheet(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam("classId") UUID classId,
            @RequestParam("subjectId") UUID subjectId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "lesson", defaultValue = "1") int lesson) {
        return service.sheet(jwt.getClaimAsString("email"), classId, subjectId, date, lesson);
    }

    @PutMapping
    public AttendanceSheet save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SaveAttendanceRequest request) {
        return service.save(jwt.getClaimAsString("email"), request);
    }
}
