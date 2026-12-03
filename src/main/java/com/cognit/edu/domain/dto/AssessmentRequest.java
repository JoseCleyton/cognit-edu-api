package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AssessmentRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 2000) String description,
        @NotNull LocalDate appliedOn,
        @NotNull @DecimalMin("0.0") BigDecimal score,
        @NotNull @DecimalMin("0.01") BigDecimal maxScore,
        @NotNull UUID studentId,
        @NotNull UUID classId) {
}
