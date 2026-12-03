package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.CalendarDtos.CalendarDayRequest;
import com.cognit.edu.domain.dto.CalendarDtos.CalendarDayResponse;
import com.cognit.edu.service.SchoolCalendarService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/schools/{schoolId}/calendar")
@PreAuthorize("hasAnyRole('PROFESSOR','SECRETARIO')")
public class SchoolCalendarController {

    private final SchoolCalendarService service;

    public SchoolCalendarController(SchoolCalendarService service) {
        this.service = service;
    }

    @GetMapping
    public List<CalendarDayResponse> list(@PathVariable("schoolId") UUID schoolId, @RequestParam("year") int year) {
        return service.list(schoolId, year);
    }

    @PutMapping("/{date}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public CalendarDayResponse upsert(
            @PathVariable("schoolId") UUID schoolId,
            @PathVariable("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody CalendarDayRequest request) {
        return service.upsert(schoolId, date, request);
    }

    @DeleteMapping("/{date}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<Void> delete(
            @PathVariable("schoolId") UUID schoolId,
            @PathVariable("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        service.delete(schoolId, date);
        return ResponseEntity.noContent().build();
    }
}
