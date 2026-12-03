package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AttendanceDtos {

    private AttendanceDtos() {
    }

    public record Assignment(
            UUID classId, String className, int academicYear,
            UUID subjectId, String subjectName,
            UUID schoolId, String schoolName) {
    }

    public record MyClassesResponse(LocalDate today, int maxLessons, List<Assignment> assignments) {
    }

    public record StudentAttendance(UUID studentId, String name, String registrationNumber, boolean present) {
    }

    public record AttendanceSheet(
            UUID classId, UUID subjectId, LocalDate date, int lessonNumber,
            boolean recorded, boolean schoolDay, String nonSchoolReason,
            List<StudentAttendance> students) {
    }

    public record SaveAttendanceRequest(
            @NotNull UUID classId,
            @NotNull UUID subjectId,
            @NotNull LocalDate date,
            @Min(1) @Max(12) int lessonNumber,
            @NotNull List<UUID> presentStudentIds) {
    }
}
