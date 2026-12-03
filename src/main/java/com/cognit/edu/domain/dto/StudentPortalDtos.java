package com.cognit.edu.domain.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class StudentPortalDtos {

    private StudentPortalDtos() {
    }

    public record SubjectGrade(String subject, double average, double previousAverage) {
    }

    public record TrailItem(UUID id, String title, String type, String url, String descriptor, boolean done) {
    }

    public record Upcoming(String subject, String title, LocalDate date) {
    }

    public record StudentPortal(
            String studentName, String className, double minAverage, double overallAverage, double attendance,
            List<SubjectGrade> grades, List<TrailItem> trail, List<Upcoming> upcoming) {
    }

    public record TrailProgress(boolean done) {
    }
}
