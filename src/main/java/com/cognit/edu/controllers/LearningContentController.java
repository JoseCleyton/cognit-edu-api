package com.cognit.edu.controllers;

import com.cognit.edu.service.LearningContentService;
import com.cognit.edu.service.LearningContentService.Content;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Shared learning catalog maintained by the SaaS administrator (not tenant-scoped, no student data). */
@RestController
@RequestMapping("/api/admin/learning-content")
@PreAuthorize("hasRole('MASTER_ADMIN')")
public class LearningContentController {

    public record ContentRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Pattern(regexp = "VIDEO|LEITURA|DESAFIO") String type,
            @NotBlank @Pattern(regexp = "^EF[0-9]{2}[A-Z]{2}[0-9]{2,3}$", message = "must be a BNCC code such as EF06MA07")
            String descriptorCode,
            @NotBlank @Size(max = 100) String component,
            @NotBlank @Size(max = 500) @Pattern(regexp = "^https?://\\S+$", message = "must be an http(s) URL") String url,
            @Size(max = 1000) String description) {
    }

    private final LearningContentService service;

    public LearningContentController(LearningContentService service) {
        this.service = service;
    }

    @GetMapping
    public List<Content> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Content create(@Valid @RequestBody ContentRequest request) {
        try {
            return service.create(request.title(), request.type(), request.descriptorCode(), request.component(),
                    request.url(), request.description());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Conteúdo já cadastrado para este descritor");
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        if (!service.delete(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found");
        }
    }
}
