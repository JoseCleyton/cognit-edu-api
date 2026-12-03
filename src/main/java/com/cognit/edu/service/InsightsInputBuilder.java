package com.cognit.edu.service;

import com.cognit.edu.domain.dto.ExamDtos.AnswerGrid;
import com.cognit.edu.domain.dto.ExamDtos.DescriptorPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamResponse;
import com.cognit.edu.domain.dto.ExamDtos.QuestionPerformance;
import com.cognit.edu.domain.dto.ExamDtos.QuestionResponse;
import com.cognit.edu.domain.dto.ExamDtos.StudentAnswers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Builds the model input from aggregated data only. Student names, registration numbers, e-mails and ids
 * never reach the prompt: students are represented by anonymous reinforcement group labels.
 */
public final class InsightsInputBuilder {

    static final double WEAK_THRESHOLD = 50.0;
    static final int MAX_GROUPS = 5;

    private InsightsInputBuilder() {
    }

    public record Group(List<String> descriptors, List<UUID> studentIds) {
    }

    public record Input(String prompt, Map<String, Group> groups, Set<String> descriptorCodes) {
    }

    public static Input build(ExamResponse exam, AnswerGrid grid, ExamPerformance performance) {
        Map<String, Group> groups = groupStudents(exam, grid);
        Set<String> codes = new LinkedHashSet<>();
        performance.byDescriptor().forEach(d -> codes.add(d.code()));

        StringBuilder sb = new StringBuilder();
        sb.append("Alunos avaliados: ").append(performance.gradedStudents()).append('\n');
        sb.append(String.format(Locale.ROOT, "Média da turma: %.1f%%%n", performance.averagePercentage()));
        sb.append("\nDescritores (código | habilidade | acerto%):\n");
        for (DescriptorPerformance d : performance.byDescriptor()) {
            sb.append(d.code()).append(" | ")
                    .append(d.description() == null ? "sem descrição" : clean(d.description())).append(" | ")
                    .append(String.format(Locale.ROOT, "%.0f%%", d.mastery())).append('\n');
        }

        sb.append("\nQuestões com acerto abaixo de 50% (posição | descritor | gabarito | alternativas marcadas):\n");
        boolean any = false;
        for (QuestionPerformance q : performance.byQuestion()) {
            if (q.graded() > 0 && q.hitRate() < WEAK_THRESHOLD) {
                any = true;
                sb.append(q.position()).append(" | ").append(q.descriptorCode()).append(" | ")
                        .append(q.correctOption()).append(" | ").append(q.optionCounts()).append('\n');
            }
        }
        if (!any) {
            sb.append("nenhuma\n");
        }

        sb.append("\nGrupos de reforço (rótulo | quantidade de alunos | descritores com baixo acerto):\n");
        if (groups.isEmpty()) {
            sb.append("nenhum\n");
        }
        groups.forEach((label, g) -> sb.append(label).append(" | ").append(g.studentIds().size())
                .append(" | ").append(String.join(", ", g.descriptors())).append('\n'));
        return new Input(sb.toString(), groups, codes);
    }

    static Map<String, Group> groupStudents(ExamResponse exam, AnswerGrid grid) {
        List<QuestionResponse> questions = exam.questions();
        Map<String, List<UUID>> bySignature = new HashMap<>();
        Map<String, List<String>> signatureDescriptors = new HashMap<>();
        for (StudentAnswers student : grid.students()) {
            Map<String, int[]> perDescriptor = new TreeMap<>();
            for (int i = 0; i < questions.size() && i < student.answers().size(); i++) {
                String chosen = student.answers().get(i);
                if (chosen == null || chosen.isBlank()) {
                    continue;
                }
                int[] counts = perDescriptor.computeIfAbsent(questions.get(i).descriptorCode(), k -> new int[2]);
                counts[1]++;
                if (chosen.equalsIgnoreCase(questions.get(i).correctOption())) {
                    counts[0]++;
                }
            }
            Set<String> weak = new TreeSet<>();
            perDescriptor.forEach((code, c) -> {
                if (c[0] * 100.0 / c[1] < WEAK_THRESHOLD) {
                    weak.add(code);
                }
            });
            if (!weak.isEmpty()) {
                String signature = String.join(",", weak);
                bySignature.computeIfAbsent(signature, k -> new ArrayList<>()).add(student.studentId());
                signatureDescriptors.put(signature, new ArrayList<>(weak));
            }
        }
        List<Map.Entry<String, List<UUID>>> ordered = bySignature.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, List<UUID>>>comparingInt(e -> -e.getValue().size())
                        .thenComparing(Map.Entry::getKey))
                .limit(MAX_GROUPS)
                .toList();
        Map<String, Group> groups = new LinkedHashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            Map.Entry<String, List<UUID>> entry = ordered.get(i);
            groups.put("Grupo " + (char) ('A' + i),
                    new Group(signatureDescriptors.get(entry.getKey()), entry.getValue()));
        }
        return groups;
    }

    private static String clean(String text) {
        return text.replaceAll("[\\r\\n<>]+", " ");
    }
}
