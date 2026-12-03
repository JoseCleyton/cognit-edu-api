package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.PrincipalRequest;
import com.cognit.edu.domain.dto.PrincipalResponse;
import com.cognit.edu.service.PrincipalService;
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
@RequestMapping("/api/principals")
@PreAuthorize("hasAnyRole('PROFESSOR','SECRETARIO')")
public class PrincipalController {

    private final PrincipalService service;

    public PrincipalController(PrincipalService service) {
        this.service = service;
    }

    @GetMapping
    public List<PrincipalResponse> list() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public PrincipalResponse get(@PathVariable("id") UUID id) {
        return service.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<PrincipalResponse> create(@Valid @RequestBody PrincipalRequest request) {
        PrincipalResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/api/principals/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public PrincipalResponse update(@PathVariable("id") UUID id, @Valid @RequestBody PrincipalRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIO')")
    public ResponseEntity<Void> delete(@PathVariable("id") UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
