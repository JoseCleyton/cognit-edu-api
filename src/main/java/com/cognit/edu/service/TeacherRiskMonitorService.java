package com.cognit.edu.service;

import com.cognit.edu.domain.Teacher;
import com.cognit.edu.tenant.TenantContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Flags at-risk students in the logged-in teacher's classes, using the same rules as the network dashboard. */
@Service
public class TeacherRiskMonitorService {

    private static final int MIN_ATTENDANCE_RECORDS = 5;
    private static final double EVASION_MODERATE_RATE = 0.25;
    private static final double EVASION_HIGH_RATE = 0.35;
    private static final double EVASION_CRITICAL_RATE = 0.5;

    public record RiskAlert(UUID studentId, String student, UUID classId, String className, String type,
                            String level, double probability, String reason) {
    }

    public record RiskMonitor(int studentsAtRisk, int critical, List<RiskAlert> alerts) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final TeacherAssignmentService assignmentService;

    public TeacherRiskMonitorService(JdbcTemplate jdbcTemplate, TeacherAssignmentService assignmentService) {
        this.jdbcTemplate = jdbcTemplate;
        this.assignmentService = assignmentService;
    }

    public RiskMonitor monitor(String email) {
        List<UUID> classIds = assignmentService.assignedTeachers(email).stream()
                .map(Teacher::getSchoolClass).map(c -> c.getId()).distinct().toList();
        if (classIds.isEmpty()) {
            return new RiskMonitor(0, 0, List.of());
        }
        String schema = TenantContext.getTenantId();
        TenantContext.validateTenantId(schema);
        String placeholders = classIds.stream().map(id -> "?").collect(Collectors.joining(","));
        List<RiskAlert> alerts = new ArrayList<>();
        academicRisk(schema, placeholders, classIds, alerts);
        evasionRisk(schema, placeholders, classIds, alerts);
        alerts.sort(Comparator.comparingInt((RiskAlert a) -> levelRank(a.level())).reversed()
                .thenComparing(Comparator.comparingDouble(RiskAlert::probability).reversed()));
        Set<UUID> students = new HashSet<>();
        Set<UUID> critical = new HashSet<>();
        for (RiskAlert alert : alerts) {
            students.add(alert.studentId());
            if ("CRITICO".equals(alert.level())) {
                critical.add(alert.studentId());
            }
        }
        return new RiskMonitor(students.size(), critical.size(), alerts);
    }

    private void academicRisk(String schema, String placeholders, List<UUID> classIds, List<RiskAlert> alerts) {
        jdbcTemplate.query("""
                SELECT st.id AS student_id, st.name AS student, c.id AS class_id, c.name AS class_name,
                       avg(a.score / NULLIF(a.max_score, 0) * 10) AS average, count(*) AS n,
                       coalesce(ay.min_average, %3$s) AS min_average
                FROM %1$s.assessment a
                JOIN %1$s.student st ON st.id = a.student_id
                JOIN %1$s.school_class c ON c.id = st.class_id
                LEFT JOIN %1$s.academic_year ay ON ay.school_id = c.school_id AND ay.active
                WHERE a.max_score > 0 AND c.id IN (%2$s)
                  AND (ay.id IS NULL OR a.applied_on BETWEEN ay.start_date AND ay.end_date)
                GROUP BY st.id, st.name, c.id, c.name, ay.min_average
                HAVING avg(a.score / NULLIF(a.max_score, 0) * 10) < coalesce(ay.min_average, %3$s)
                """.formatted(schema, placeholders, AcademicRules.DEFAULT_MIN_AVERAGE), rs -> {
            double average = rs.getDouble("average");
            double min = rs.getDouble("min_average");
            alerts.add(new RiskAlert(UUID.fromString(rs.getString("student_id")), rs.getString("student"),
                    UUID.fromString(rs.getString("class_id")), rs.getString("class_name"), "RETENCAO",
                    AcademicRules.riskLevel(average, min), round(1 - average / 10),
                    "Média %.1f (mínima %.1f) em %d avaliações".formatted(average, min, rs.getLong("n"))));
        }, classIds.toArray());
    }

    private void evasionRisk(String schema, String placeholders, List<UUID> classIds, List<RiskAlert> alerts) {
        jdbcTemplate.query("""
                SELECT st.id AS student_id, st.name AS student, c.id AS class_id, c.name AS class_name,
                       count(*) AS n, count(*) FILTER (WHERE NOT r.present) AS absences
                FROM %1$s.attendance_record r
                JOIN %1$s.attendance_session se ON se.id = r.session_id
                JOIN %1$s.student st ON st.id = r.student_id
                JOIN %1$s.school_class c ON c.id = st.class_id
                LEFT JOIN %1$s.academic_year ay ON ay.school_id = c.school_id AND ay.active
                WHERE se.session_date >= current_date - 30 AND c.id IN (%2$s)
                  AND (ay.id IS NULL OR se.session_date BETWEEN ay.start_date AND ay.end_date)
                GROUP BY st.id, st.name, c.id, c.name
                HAVING count(*) >= %3$d
                   AND count(*) FILTER (WHERE NOT r.present)::numeric / count(*) >= %4$s
                """.formatted(schema, placeholders, MIN_ATTENDANCE_RECORDS, EVASION_MODERATE_RATE), rs -> {
            double rate = (double) rs.getLong("absences") / rs.getLong("n");
            String level = rate >= EVASION_CRITICAL_RATE ? "CRITICO"
                    : rate >= EVASION_HIGH_RATE ? "ALTO" : "MODERADO";
            alerts.add(new RiskAlert(UUID.fromString(rs.getString("student_id")), rs.getString("student"),
                    UUID.fromString(rs.getString("class_id")), rs.getString("class_name"), "EVASAO", level,
                    round(rate), "Frequência de %d%% nos últimos 30 dias".formatted(Math.round((1 - rate) * 100))));
        }, classIds.toArray());
    }

    private static int levelRank(String level) {
        return switch (level) {
            case "CRITICO" -> 3;
            case "ALTO" -> 2;
            default -> 1;
        };
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
