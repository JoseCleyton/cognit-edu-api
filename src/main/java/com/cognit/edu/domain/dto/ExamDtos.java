package com.cognit.edu.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ExamDtos {

    public static final int MAX_QUESTIONS = 60;
    public static final String DESCRIPTOR_PATTERN = "^[A-Z]{2}[0-9]{2}[A-Z]{2,3}[0-9]{2,3}$";

    private ExamDtos() {
    }

    public record QuestionInput(
            @NotBlank @Pattern(regexp = DESCRIPTOR_PATTERN, message = "must be a BNCC code such as EF06MA07")
            String descriptorCode,
            @NotBlank @Pattern(regexp = "^[A-E]$", message = "must be A, B, C, D or E") String correctOption,
            @Size(max = 500) String statement) {
    }

    public record CreateExamRequest(
            @NotNull UUID classId,
            @NotNull UUID subjectId,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String description,
            @NotNull LocalDate appliedOn,
            @NotEmpty @Size(max = MAX_QUESTIONS) List<@Valid QuestionInput> questions) {
    }

    public record QuestionResponse(
            UUID id, int position, String descriptorCode, String descriptorDescription,
            String correctOption, String statement) {
    }

    public record ExamSummary(UUID id, String title, LocalDate appliedOn, int questionCount, int gradedStudents) {
    }

    public record ExamResponse(
            UUID id, UUID classId, UUID subjectId, String title, String description, LocalDate appliedOn,
            BigDecimal maxScore, boolean hasAnswers, List<QuestionResponse> questions) {
    }

    public record StudentAnswers(
            UUID studentId, String name, String registrationNumber, List<String> answers, BigDecimal score) {
    }

    public record AnswerGrid(UUID examId, int questionCount, double minAverage, List<StudentAnswers> students) {
    }

    public record StudentAnswersInput(
            @NotNull UUID studentId,
            @NotNull List<@Pattern(regexp = "^[A-Ea-e]?$", message = "must be A-E or blank") String> answers) {
    }

    public record SaveAnswersRequest(@NotEmpty List<@Valid StudentAnswersInput> students) {
    }

    public record QuestionPerformance(
            int position, String descriptorCode, String correctOption, int correct, int graded,
            double hitRate, Map<String, Integer> optionCounts) {
    }

    public record DescriptorPerformance(
            String code, String description, int questions, int hits, int attempts, double mastery) {
    }

    public record ExamPerformance(
            UUID examId, String title, int gradedStudents, double averagePercentage,
            List<DescriptorPerformance> byDescriptor, List<QuestionPerformance> byQuestion) {
    }
}
