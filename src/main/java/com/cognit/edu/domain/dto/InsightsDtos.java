package com.cognit.edu.domain.dto;

import com.cognit.edu.ai.InsightsReport;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InsightsDtos {

    private InsightsDtos() {
    }

    public record StudentRef(UUID id, String name) {
    }

    public record GroupView(String label, List<String> descriptors, List<StudentRef> students, String strategy) {
    }

    public record InsightsResponse(
            UUID id, UUID examId, String status, String model, String error, Instant generatedAt,
            boolean validatedByTeacher, Instant validatedAt, InsightsReport report, List<GroupView> groups) {
    }
}
