package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record SchoolClassRequest(
        @NotBlank @Size(max = 100) String name,
        @Min(2000) @Max(2100) int academicYear,
        @NotNull UUID schoolId) {
}
