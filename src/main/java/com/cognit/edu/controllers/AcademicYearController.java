package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.AcademicYearDtos.AcademicYearResponse;
import com.cognit.edu.domain.dto.AcademicYearDtos.MinAverageRequest;
import com.cognit.edu.domain.dto.AcademicYearDtos.StartRequest;
import com.cognit.edu.service.AcademicYearService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/schools/{schoolId}/academic-years")
@PreAuthorize("hasAnyRole('PROFESSOR','SECRETARIO')")
public class AcademicYearController {

    private final AcademicYearService service;

    public AcademicYearController(AcademicYearService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('SECRETARIO')")
    public List<AcademicYearResponse> list(@PathVariable("schoolId") UUID schoolId) {
        return service.list(schoolId);
    }

    @GetMapping("/active")
    public AcademicYearResponse active(@PathVariable("schoolId") UUID schoolId) {
        return service.getActive(schoolId);
    }

    @PostMapping
    @PreAuthorize("hasRole('SECRETARIO')")
    @ResponseStatus(HttpStatus.CREATED)
    public AcademicYearResponse start(@PathVariable("schoolId") UUID schoolId, @Valid @RequestBody StartRequest request) {
        return service.start(schoolId, request);
    }

    @PutMapping("/{id}/min-average")
    @PreAuthorize("hasRole('SECRETARIO')")
    public AcademicYearResponse updateMinAverage(
            @PathVariable("schoolId") UUID schoolId, @PathVariable("id") UUID id,
            @Valid @RequestBody MinAverageRequest request) {
        return service.updateMinAverage(schoolId, id, request);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasRole('SECRETARIO')")
    public AcademicYearResponse close(@PathVariable("schoolId") UUID schoolId, @PathVariable("id") UUID id) {
        return service.close(schoolId, id);
    }
}
