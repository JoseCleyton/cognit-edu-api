package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.SchoolRequest;
import com.cognit.edu.domain.dto.SchoolResponse;
import com.cognit.edu.service.SchoolService;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/schools")
@PreAuthorize("hasAnyRole('PROFESSOR','SECRETARIO')")
public class SchoolController {

    private final SchoolService service;

    public SchoolController(SchoolService service) {
        this.service = service;
    }

    @GetMapping
    public List<SchoolResponse> list() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public SchoolResponse get(@PathVariable("id") UUID id) {
        return service.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<SchoolResponse> create(@Valid @RequestBody SchoolRequest request) {
        SchoolResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/api/schools/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public SchoolResponse update(@PathVariable("id") UUID id, @Valid @RequestBody SchoolRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<Void> delete(@PathVariable("id") UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
