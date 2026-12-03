package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cognit.edu.ai.InsightsAssistant;
import com.cognit.edu.ai.InsightsReport;
import com.cognit.edu.ai.InsightsReport.ActionItem;
import com.cognit.edu.ai.InsightsReport.GroupStrategy;
import com.cognit.edu.ai.InsightsReport.RootCause;
import com.cognit.edu.domain.dto.ExamDtos.AnswerGrid;
import com.cognit.edu.domain.dto.ExamDtos.DescriptorPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamResponse;
import com.cognit.edu.domain.dto.ExamDtos.QuestionPerformance;
import com.cognit.edu.domain.dto.ExamDtos.QuestionResponse;
import com.cognit.edu.domain.dto.ExamDtos.StudentAnswers;
import com.cognit.edu.service.InsightsInputBuilder.Input;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.Result;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class InsightsServiceTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private final UUID lucas = UUID.randomUUID();
    private final UUID maria = UUID.randomUUID();
    private final UUID rafael = UUID.randomUUID();

    private Input input() {
        List<QuestionResponse> questions = List.of(
                new QuestionResponse(UUID.randomUUID(), 1, "EF06MA07", "d1", "A", null),
                new QuestionResponse(UUID.randomUUID(), 2, "EF06MA08", "d2", "B", null));
        ExamResponse exam = new ExamResponse(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Prova",
                null, LocalDate.now(), BigDecimal.TEN, true, questions);
        AnswerGrid grid = new AnswerGrid(exam.id(), 2, 6.0, List.of(
                new StudentAnswers(lucas, "Lucas Silva", "MAT-001", List.of("B", "B"), BigDecimal.ONE),
                new StudentAnswers(maria, "Maria Souza", "MAT-002", List.of("C", "B"), BigDecimal.ONE),
                new StudentAnswers(rafael, "Rafael Lima", "MAT-003", List.of("A", "B"), BigDecimal.TEN)));
        ExamPerformance performance = new ExamPerformance(exam.id(), "Prova", 3, 60.0,
                List.of(new DescriptorPerformance("EF06MA07", "d1", 1, 1, 3, 33.0),
                        new DescriptorPerformance("EF06MA08", "d2", 1, 3, 3, 100.0)),
                List.of(new QuestionPerformance(1, "EF06MA07", "A", 1, 3, 33.0, Map.of("A", 1, "B", 1, "C", 1))));
        return InsightsInputBuilder.build(exam, grid, performance);
    }

    private static InsightsReport report(String code, String label) {
        return new InsightsReport("Resumo", List.of(new RootCause(code, "Equívoco")),
                List.of(new ActionItem("Revisar", "HIGH", "1 semana")),
                List.of(new GroupStrategy(label, "Reforço")));
    }

    private static Result<InsightsReport> result(InsightsReport report) {
        return Result.<InsightsReport>builder().content(report).tokenUsage(new TokenUsage(10, 5)).build();
    }

    @Test
    void promptContainsNoPersonalData() {
        Input input = input();
        String prompt = input.prompt();
        for (String personal : List.of("Lucas", "Maria", "Rafael", "MAT-00", lucas.toString(), maria.toString())) {
            assertFalse(prompt.contains(personal), personal);
        }
        assertEquals(1, input.groups().size());
        assertEquals(2, input.groups().get("Grupo A").studentIds().size());
        assertTrue(prompt.contains("Grupo A"));
    }

    @Test
    void acceptsValidReport() {
        InsightsAssistant ai = (data, feedback) -> result(report("EF06MA07", "Grupo A"));
        assertEquals(15, InsightsService.generate(ai, VALIDATOR, input()).tokens());
    }

    @Test
    void repairsOnceThenSucceeds() {
        AtomicInteger calls = new AtomicInteger();
        List<String> feedbacks = new ArrayList<>();
        InsightsAssistant ai = (data, feedback) -> {
            feedbacks.add(feedback);
            return result(calls.incrementAndGet() == 1 ? report("EF99XX99", "Grupo A") : report("EF06MA07", "Grupo A"));
        };
        InsightsService.generate(ai, VALIDATOR, input());
        assertEquals(2, calls.get());
        assertTrue(feedbacks.get(1).contains("EF99XX99"));
    }

    @Test
    void failsAfterSecondInvalidAnswer() {
        AtomicInteger calls = new AtomicInteger();
        InsightsAssistant ai = (data, feedback) -> {
            calls.incrementAndGet();
            return result(report("EF06MA07", "Grupo Z"));
        };
        assertThrows(RuntimeException.class, () -> InsightsService.generate(ai, VALIDATOR, input()));
        assertEquals(2, calls.get());
    }
}
