package com.cognit.edu.controllers;

import com.cognit.edu.service.BnccCatalogService;
import com.cognit.edu.service.BnccCatalogService.Descriptor;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bncc/descriptors")
@PreAuthorize("hasAnyRole('PROFESSOR', 'SECRETARIO')")
public class BnccController {

    private final BnccCatalogService service;

    public BnccController(BnccCatalogService service) {
        this.service = service;
    }

    @GetMapping
    public List<Descriptor> search(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "component", required = false) String component) {
        return service.search(query, component);
    }
}
