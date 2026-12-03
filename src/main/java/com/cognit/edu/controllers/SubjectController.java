package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.SubjectRequest;
import com.cognit.edu.domain.dto.SubjectResponse;
import com.cognit.edu.service.SubjectService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/subjects")
@PreAuthorize("hasAnyRole('PROFESSOR','SECRETARIO')")
public class SubjectController {

    private final SubjectService service;

    public SubjectController(SubjectService service) {
        this.service = service;
    }

    @GetMapping
    public List<SubjectResponse> list(@RequestParam(name = "schoolId", required = false) UUID schoolId) {
        return service.findAll(schoolId);
    }

    @GetMapping("/{id}")
    public SubjectResponse get(@PathVariable("id") UUID id) {
        return service.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<SubjectResponse> create(@Valid @RequestBody SubjectRequest request) {
        SubjectResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/api/subjects/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public SubjectResponse update(@PathVariable("id") UUID id, @Valid @RequestBody SubjectRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<Void> delete(@PathVariable("id") UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
