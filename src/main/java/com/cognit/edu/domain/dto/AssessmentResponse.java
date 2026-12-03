package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.Assessment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AssessmentResponse(UUID id, String title, String description, LocalDate appliedOn, BigDecimal score,
                                 BigDecimal maxScore, UUID studentId, UUID classId) {

    public static AssessmentResponse from(Assessment a) {
        return new AssessmentResponse(a.getId(), a.getTitle(), a.getDescription(), a.getAppliedOn(), a.getScore(),
                a.getMaxScore(), a.getStudent().getId(), a.getSchoolClass().getId());
    }
}
