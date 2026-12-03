package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.AcademicYear;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public final class AcademicYearDtos {

    private AcademicYearDtos() {
    }

    public record StartRequest(
            @Min(2000) @Max(2100) int year,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotNull @DecimalMin("0.0") @DecimalMax("10.0") BigDecimal minAverage) {
    }

    public record MinAverageRequest(@NotNull @DecimalMin("0.0") @DecimalMax("10.0") BigDecimal minAverage) {
    }

    public record AcademicYearResponse(
            UUID id, UUID schoolId, int year, LocalDate startDate, LocalDate endDate, BigDecimal minAverage,
            boolean active) {

        public static AcademicYearResponse from(AcademicYear y) {
            return new AcademicYearResponse(y.getId(), y.getSchool().getId(), y.getYear(), y.getStartDate(),
                    y.getEndDate(), y.getMinAverage(), y.isActive());
        }
    }
}
