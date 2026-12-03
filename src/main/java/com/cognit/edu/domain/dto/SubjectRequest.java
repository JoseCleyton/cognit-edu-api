package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record SubjectRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull UUID schoolId) {
}
