package com.cognit.edu.service;

import com.cognit.edu.ai.InsightsAssistant;
import com.cognit.edu.ai.InsightsReport;
import com.cognit.edu.config.AsyncConfig;
import com.cognit.edu.domain.Student;
import com.cognit.edu.domain.dto.ExamDtos.AnswerGrid;
import com.cognit.edu.domain.dto.ExamDtos.ExamPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamResponse;
import com.cognit.edu.domain.dto.InsightsDtos.GroupView;
import com.cognit.edu.domain.dto.InsightsDtos.InsightsResponse;
import com.cognit.edu.domain.dto.InsightsDtos.StudentRef;
import com.cognit.edu.domain.repository.StudentRepository;
import com.cognit.edu.service.InsightsInputBuilder.Group;
import com.cognit.edu.service.InsightsInputBuilder.Input;
import com.cognit.edu.tenant.TenantContext;
import dev.langchain4j.service.Result;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
public class InsightsService {

    private static final Logger log = LoggerFactory.getLogger(InsightsService.class);
    private static final int PENDING_TTL_MINUTES = 5;
    private static final int MAX_ATTEMPTS = 2;

    private final ExamService examService;
    private final StudentRepository studentRepository;
    private final JdbcTemplate jdbc;
    private final ObjectProvider<InsightsAssistant> assistant;
    private final Validator validator;
    private final JsonMapper mapper;
    private final Executor executor;
    private final String model;
    private final int dailyLimit;

    public InsightsService(
            ExamService examService, StudentRepository studentRepository, JdbcTemplate jdbc,
            ObjectProvider<InsightsAssistant> assistant, Validator validator, JsonMapper mapper,
            @Qualifier(AsyncConfig.AI_EXECUTOR) Executor executor,
            @Value("${cognit.ai.model}") String model, @Value("${cognit.ai.daily-limit}") int dailyLimit) {
        this.examService = examService;
        this.studentRepository = studentRepository;
        this.jdbc = jdbc;
        this.assistant = assistant;
        this.validator = validator;
        this.mapper = mapper;
        this.executor = executor;
        this.model = model;
        this.dailyLimit = dailyLimit;
    }

    /** Returns the cached diagnosis for the current data, or starts a new asynchronous generation. */
    public InsightsResponse trigger(String email, UUID examId) {
        ExamResponse exam = examService.get(email, examId);
        ExamPerformance performance = examService.performance(email, examId);
        if (performance.gradedStudents() == 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Lance as respostas antes de gerar insights");
        }
        AnswerGrid grid = examService.answers(email, examId);
        Input input = InsightsInputBuilder.build(exam, grid, performance);
        String hash = sha256(input.prompt() + input.groups().entrySet().stream()
                .map(e -> e.getKey() + e.getValue().studentIds()).collect(Collectors.joining()));
        String schema = schema();

        List<Row> cached = jdbc.query("""
                SELECT * FROM %s.learning_diagnosis
                WHERE exam_id = ? AND data_hash = ?
                  AND (status = 'READY' OR (status = 'PENDING' AND created_at > now() - interval '%d minutes'))
                ORDER BY created_at DESC LIMIT 1""".formatted(schema, PENDING_TTL_MINUTES),
                (rs, i) -> row(rs), examId, hash);
        if (!cached.isEmpty()) {
            return toResponse(cached.get(0));
        }

        InsightsAssistant ai = assistant.getIfAvailable();
        UUID id = UUID.randomUUID();
        if (ai == null) {
            insert(schema, id, examId, hash, "FAILED", null, "IA não configurada neste ambiente");
            return toResponse(find(schema, id));
        }
        Long today = jdbc.queryForObject("""
                SELECT count(*) FROM %s.learning_diagnosis
                WHERE model IS NOT NULL AND created_at >= date_trunc('day', now())""".formatted(schema), Long.class);
        if (today != null && today >= dailyLimit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Limite diário de insights atingido");
        }
        insert(schema, id, examId, hash, "PENDING", model, null);
        try {
            executor.execute(() -> run(ai, schema, id, input));
        } catch (RejectedExecutionException e) {
            fail(schema, id, "Fila de IA cheia, tente novamente");
        }
        return toResponse(find(schema, id));
    }

    public InsightsResponse latest(String email, UUID examId) {
        examService.get(email, examId);
        List<Row> rows = jdbc.query("""
                SELECT * FROM %s.learning_diagnosis WHERE exam_id = ?
                ORDER BY created_at DESC LIMIT 1""".formatted(schema()), (rs, i) -> row(rs), examId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nenhum insight gerado para esta avaliação");
        }
        return toResponse(rows.get(0));
    }

    public InsightsResponse validate(String email, UUID examId) {
        InsightsResponse current = latest(email, examId);
        if (!"READY".equals(current.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Só é possível validar insights prontos");
        }
        jdbc.update("""
                UPDATE %s.learning_diagnosis SET validated_by_teacher = TRUE, validated_at = now()
                WHERE id = ?""".formatted(schema()), current.id());
        return toResponse(find(schema(), current.id()));
    }

    private void run(InsightsAssistant ai, String schema, UUID id, Input input) {
        long started = System.currentTimeMillis();
        try {
            Generated generated = generate(ai, validator, input);
            String report = mapper.writeValueAsString(generated.report());
            String members = mapper.writeValueAsString(input.groups());
            jdbc.update("""
                    UPDATE %s.learning_diagnosis
                    SET status = 'READY', report = ?, group_members = ?, tokens = ?, latency_ms = ?,
                        generated_at = now(), error = NULL
                    WHERE id = ?""".formatted(schema), report, members, generated.tokens(),
                    (int) (System.currentTimeMillis() - started), id);
        } catch (RuntimeException e) {
            log.warn("Insights generation failed for diagnosis {}: {}", id, e.toString());
            fail(schema, id, "Não foi possível gerar um diagnóstico válido");
        }
    }

    public record Generated(InsightsReport report, Integer tokens) {
    }

    /** Calls the model, validates the output and retries once with the validation errors as feedback. */
    static Generated generate(InsightsAssistant ai, Validator validator, Input input) {
        String feedback = "";
        int tokens = 0;
        RuntimeException last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                Result<InsightsReport> result = ai.generate(input.prompt(), feedback);
                if (result.tokenUsage() != null && result.tokenUsage().totalTokenCount() != null) {
                    tokens += result.tokenUsage().totalTokenCount();
                }
                List<String> problems = problems(result.content(), validator, input);
                if (problems.isEmpty()) {
                    return new Generated(result.content(), tokens);
                }
                last = new IllegalStateException(String.join("; ", problems));
                feedback = "Sua resposta anterior foi inválida (" + String.join("; ", problems)
                        + "). Corrija e responda novamente.";
            } catch (RuntimeException e) {
                last = e;
                feedback = "Sua resposta anterior não pôde ser interpretada. Responda novamente no formato pedido.";
            }
        }
        throw last;
    }

    static List<String> problems(InsightsReport report, Validator validator, Input input) {
        List<String> problems = new ArrayList<>();
        if (report == null) {
            problems.add("resposta vazia");
            return problems;
        }
        for (ConstraintViolation<InsightsReport> v : validator.validate(report)) {
            problems.add(v.getPropertyPath() + " " + v.getMessage());
        }
        report.rootCauses().stream().filter(c -> c != null && !input.descriptorCodes().contains(c.descriptorCode()))
                .forEach(c -> problems.add("descritor inexistente " + c.descriptorCode()));
        if (report.groups() != null) {
            report.groups().stream().filter(g -> g != null && !input.groups().containsKey(g.label()))
                    .forEach(g -> problems.add("grupo inexistente " + g.label()));
        }
        return problems;
    }

    private InsightsResponse toResponse(Row row) {
        InsightsReport report = null;
        List<GroupView> groups = List.of();
        if (row.report() != null) {
            report = mapper.readValue(row.report(), InsightsReport.class);
            Map<String, Group> members = row.members() == null ? Map.of()
                    : mapper.readValue(row.members(), new TypeReference<Map<String, Group>>() { });
            Map<UUID, String> names = new LinkedHashMap<>();
            studentRepository.findAllById(members.values().stream().flatMap(g -> g.studentIds().stream()).toList())
                    .forEach((Student s) -> names.put(s.getId(), s.getName()));
            Map<String, String> strategies = new LinkedHashMap<>();
            if (report.groups() != null) {
                report.groups().forEach(g -> strategies.put(g.label(), g.strategy()));
            }
            groups = members.entrySet().stream()
                    .map(e -> new GroupView(e.getKey(), e.getValue().descriptors(),
                            e.getValue().studentIds().stream()
                                    .filter(names::containsKey).map(id -> new StudentRef(id, names.get(id))).toList(),
                            strategies.get(e.getKey())))
                    .toList();
        }
        return new InsightsResponse(row.id(), row.examId(), row.status(), row.model(), row.error(),
                row.generatedAt(), row.validated(), row.validatedAt(), report, groups);
    }

    private void insert(String schema, UUID id, UUID examId, String hash, String status, String modelName, String error) {
        jdbc.update("""
                INSERT INTO %s.learning_diagnosis (id, exam_id, data_hash, status, model, error, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now())""".formatted(schema), id, examId, hash, status, modelName, error);
    }

    private void fail(String schema, UUID id, String error) {
        jdbc.update("UPDATE %s.learning_diagnosis SET status = 'FAILED', error = ? WHERE id = ?".formatted(schema),
                error, id);
    }

    private Row find(String schema, UUID id) {
        return jdbc.queryForObject("SELECT * FROM %s.learning_diagnosis WHERE id = ?".formatted(schema),
                (rs, i) -> row(rs), id);
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp generated = rs.getTimestamp("generated_at");
        Timestamp validated = rs.getTimestamp("validated_at");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("exam_id", UUID.class), rs.getString("status"),
                rs.getString("model"), rs.getString("report"), rs.getString("group_members"), rs.getString("error"),
                generated == null ? null : generated.toInstant(), rs.getBoolean("validated_by_teacher"),
                validated == null ? null : validated.toInstant());
    }

    private record Row(UUID id, UUID examId, String status, String model, String report, String members,
                       String error, Instant generatedAt, boolean validated, Instant validatedAt) {
    }

    private static String schema() {
        String schema = TenantContext.getTenantId();
        TenantContext.validateTenantId(schema);
        return "\"" + schema + "\"";
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
