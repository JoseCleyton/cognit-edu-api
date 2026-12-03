package com.cognit.edu.service;

import com.cognit.edu.master.NetworkDashboardSnapshot;
import com.cognit.edu.master.NetworkDashboardSnapshotRepository;
import com.cognit.edu.tenant.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Reads every active tenant schema of a network and stores the consolidated metrics
 * in cognitedu_master.network_dashboard_snapshot.
 */
@Service
public class NetworkDashboardConsolidationService {

    private static final Logger log = LoggerFactory.getLogger(NetworkDashboardConsolidationService.class);

    private static final double RISK_THRESHOLD = AcademicRules.DEFAULT_MIN_AVERAGE;
    private static final int MAX_ALERTS_PER_TENANT = 50;
    private static final int MAX_ALERTS = 20;
    private static final int MIN_ATTENDANCE_RECORDS = 5;
    private static final double EVASION_MODERATE_RATE = 0.25;
    private static final double EVASION_HIGH_RATE = 0.35;
    private static final double EVASION_CRITICAL_RATE = 0.5;

    private static final String SCORE_10 = "(a.score / NULLIF(a.max_score, 0) * 10)";

    private final JdbcTemplate jdbcTemplate;
    private final NetworkDashboardSnapshotRepository snapshotRepository;

    public NetworkDashboardConsolidationService(
            JdbcTemplate jdbcTemplate, NetworkDashboardSnapshotRepository snapshotRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.snapshotRepository = snapshotRepository;
    }

    public void consolidateAllNetworks() {
        List<UUID> networkIds = jdbcTemplate.query(
                "SELECT id FROM cognitedu_master.network WHERE active = TRUE",
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        for (UUID networkId : networkIds) {
            try {
                consolidate(networkId);
            } catch (RuntimeException exception) {
                log.error("Dashboard consolidation failed for network {}", networkId, exception);
            }
        }
    }

    public void consolidate(UUID networkId) {
        List<String> schemas = jdbcTemplate.queryForList(
                "SELECT schema_name FROM cognitedu_master.tenant WHERE network_id = ? AND active = TRUE",
                String.class, networkId);

        Totals totals = new Totals();
        for (String schema : schemas) {
            try {
                TenantContext.validateTenantId(schema);
                collect(schema, totals);
            } catch (RuntimeException exception) {
                // One broken tenant must not hide the rest of the network.
                log.error("Skipping tenant schema {} during consolidation", schema, exception);
            }
        }

        Instant now = Instant.now();
        snapshotRepository.save(new NetworkDashboardSnapshot(networkId, now, totals.toMetrics()));
        log.info("Dashboard consolidated for network {} ({} tenant schemas).", networkId, schemas.size());
    }

    private void collect(String schema, Totals totals) {
        String s = "\"" + schema + "\"";

        jdbcTemplate.query("""
                SELECT sc.name,
                  (SELECT count(*) FROM %1$s.student st JOIN %1$s.school_class c ON c.id = st.class_id
                    WHERE c.school_id = sc.id) AS students,
                  (SELECT count(*) FROM %1$s.assessment a JOIN %1$s.school_class c ON c.id = a.class_id
                    WHERE c.school_id = sc.id) AS assessments,
                  (SELECT count(*) FROM %1$s.learning_diagnosis d JOIN %1$s.exam ex ON ex.id = d.exam_id
                    JOIN %1$s.school_class c ON c.id = ex.class_id
                    WHERE c.school_id = sc.id AND d.validated_by_teacher) AS ai_validated,
                  (SELECT count(DISTINCT coalesce(lower(t.email), t.id::text)) FROM %1$s.teacher t
                    WHERE t.school_id = sc.id) AS teachers,
                  (SELECT count(DISTINCT coalesce(lower(t.email), t.id::text)) FROM %1$s.teacher t
                    WHERE t.school_id = sc.id AND EXISTS (
                      SELECT 1 FROM %1$s.attendance_session se
                      JOIN %1$s.teacher st ON st.id = se.teacher_id
                      WHERE se.session_date >= current_date - 30
                        AND coalesce(lower(st.email), st.id::text) = coalesce(lower(t.email), t.id::text)
                    )) AS active_teachers
                FROM %1$s.school sc WHERE sc.active
                """.formatted(s), rs -> {
            totals.schools++;
            totals.students += rs.getLong("students");
            totals.teachers += rs.getLong("teachers");
            totals.activeTeachers += rs.getLong("active_teachers");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("schoolName", rs.getString("name"));
            row.put("activeTeachers", rs.getLong("active_teachers"));
            row.put("totalTeachers", rs.getLong("teachers"));
            row.put("assessmentsRegistered", rs.getLong("assessments"));
            row.put("aiSuggestionsValidated", rs.getLong("ai_validated"));
            totals.engagement.add(row);
        });

        jdbcTemplate.query("""
                SELECT coalesce(sum(%2$s), 0) AS total, count(*) AS n,
                  coalesce(sum(%2$s) FILTER (WHERE a.applied_on >= current_date - 30), 0) AS recent_total,
                  count(*) FILTER (WHERE a.applied_on >= current_date - 30) AS recent_n,
                  coalesce(sum(%2$s) FILTER (WHERE a.applied_on >= current_date - 60
                                              AND a.applied_on < current_date - 30), 0) AS previous_total,
                  count(*) FILTER (WHERE a.applied_on >= current_date - 60
                                    AND a.applied_on < current_date - 30) AS previous_n
                FROM %1$s.assessment a WHERE a.max_score > 0
                """.formatted(s, SCORE_10), rs -> {
            totals.scoreSum += rs.getDouble("total");
            totals.scoreCount += rs.getLong("n");
            totals.recentSum += rs.getDouble("recent_total");
            totals.recentCount += rs.getLong("recent_n");
            totals.previousSum += rs.getDouble("previous_total");
            totals.previousCount += rs.getLong("previous_n");
        });

        collectRetentionRisk(schema, s, totals);
        collectEvasionRisk(schema, s, totals);

        jdbcTemplate.query("""
                SELECT c.name AS class_name, sc.name AS school, avg(%2$s) AS average
                FROM %1$s.assessment a
                JOIN %1$s.school_class c ON c.id = a.class_id
                JOIN %1$s.school sc ON sc.id = c.school_id
                WHERE a.max_score > 0
                GROUP BY c.name, sc.name
                """.formatted(s, SCORE_10), rs -> {
            totals.heatmap
                    .computeIfAbsent(rs.getString("class_name"), key -> new TreeMap<>())
                    .put(rs.getString("school"), round(rs.getDouble("average"), 1));
        });
    }

    private void collectRetentionRisk(String schema, String s, Totals totals) {
        int[] alertsAdded = {0};
        jdbcTemplate.query("""
                SELECT st.id AS student_id, st.name AS student, c.name AS class_name, sc.name AS school,
                       avg(%2$s) AS average, count(*) AS n, coalesce(ay.min_average, %3$s) AS min_average
                FROM %1$s.assessment a
                JOIN %1$s.student st ON st.id = a.student_id
                JOIN %1$s.school_class c ON c.id = st.class_id
                JOIN %1$s.school sc ON sc.id = c.school_id
                LEFT JOIN %1$s.academic_year ay ON ay.school_id = sc.id AND ay.active
                WHERE a.max_score > 0
                  AND (ay.id IS NULL OR a.applied_on BETWEEN ay.start_date AND ay.end_date)
                GROUP BY st.id, st.name, c.name, sc.name, ay.min_average
                HAVING avg(%2$s) < coalesce(ay.min_average, %3$s)
                ORDER BY average
                """.formatted(s, SCORE_10, RISK_THRESHOLD), rs -> {
            double average = rs.getDouble("average");
            String level = AcademicRules.riskLevel(average, rs.getDouble("min_average"));
            totals.registerRisk(schema + ":" + rs.getString("student_id"), "CRITICO".equals(level));
            if (alertsAdded[0]++ < MAX_ALERTS_PER_TENANT) {
                totals.alerts.add(alert(schema, rs.getString("student_id"), rs.getString("student"),
                        rs.getString("school"), rs.getString("class_name"), "RETENCAO", level,
                        round(1 - average / 10, 2),
                        "Média %s (mínima %s) em %d avaliações".formatted(
                                round(average, 1), round(rs.getDouble("min_average"), 1), rs.getLong("n"))));
            }
        });
    }

    // Evasion proxy: share of absences over the last 30 days, ignoring students with too few attendance records.
    private void collectEvasionRisk(String schema, String s, Totals totals) {
        int[] alertsAdded = {0};
        jdbcTemplate.query("""
                SELECT st.id AS student_id, st.name AS student, c.name AS class_name, sc.name AS school,
                       count(*) AS n, count(*) FILTER (WHERE NOT r.present) AS absences
                FROM %1$s.attendance_record r
                JOIN %1$s.attendance_session se ON se.id = r.session_id
                JOIN %1$s.student st ON st.id = r.student_id
                JOIN %1$s.school_class c ON c.id = st.class_id
                JOIN %1$s.school sc ON sc.id = c.school_id
                LEFT JOIN %1$s.academic_year ay ON ay.school_id = sc.id AND ay.active
                WHERE se.session_date >= current_date - 30
                  AND (ay.id IS NULL OR se.session_date BETWEEN ay.start_date AND ay.end_date)
                GROUP BY st.id, st.name, c.name, sc.name
                HAVING count(*) >= %2$d
                   AND count(*) FILTER (WHERE NOT r.present)::numeric / count(*) >= %3$s
                ORDER BY count(*) FILTER (WHERE NOT r.present)::numeric / count(*) DESC
                """.formatted(s, MIN_ATTENDANCE_RECORDS, EVASION_MODERATE_RATE), rs -> {
            double rate = (double) rs.getLong("absences") / rs.getLong("n");
            String level = rate >= EVASION_CRITICAL_RATE ? "CRITICO"
                    : rate >= EVASION_HIGH_RATE ? "ALTO" : "MODERADO";
            totals.registerRisk(schema + ":" + rs.getString("student_id"), "CRITICO".equals(level));
            if (alertsAdded[0]++ < MAX_ALERTS_PER_TENANT) {
                totals.alerts.add(alert(schema, rs.getString("student_id"), rs.getString("student"),
                        rs.getString("school"), rs.getString("class_name"), "EVASAO", level, round(rate, 2),
                        "Frequência de %d%% nos últimos 30 dias".formatted(Math.round((1 - rate) * 100))));
            }
        });
    }

    private static Map<String, Object> alert(
            String schema, String studentId, String student, String school, String className,
            String type, String level, double probability, String reason) {
        Map<String, Object> alert = new LinkedHashMap<>();
        alert.put("id", UUID.nameUUIDFromBytes((schema + studentId + type).getBytes()).toString());
        alert.put("studentName", student);
        alert.put("schoolName", school);
        alert.put("className", className);
        alert.put("type", type);
        alert.put("level", level);
        alert.put("probability", probability);
        alert.put("reason", reason);
        return alert;
    }

    private static double round(double value, int places) {
        double factor = Math.pow(10, places);
        return Math.round(value * factor) / factor;
    }

    private static final class Totals {
        long schools;
        long students;
        long teachers;
        long activeTeachers;
        double scoreSum;
        long scoreCount;
        double recentSum;
        long recentCount;
        double previousSum;
        long previousCount;
        final java.util.Set<String> riskStudents = new java.util.HashSet<>();
        final java.util.Set<String> criticalStudents = new java.util.HashSet<>();

        // A student can be flagged for both retention and evasion but counts once.
        void registerRisk(String studentKey, boolean critical) {
            riskStudents.add(studentKey);
            if (critical) {
                criticalStudents.add(studentKey);
            }
        }
        final List<Map<String, Object>> alerts = new ArrayList<>();
        final List<Map<String, Object>> engagement = new ArrayList<>();
        final Map<String, Map<String, Double>> heatmap = new TreeMap<>();

        Map<String, Object> toMetrics() {
            double average = scoreCount > 0 ? scoreSum / scoreCount : 0;
            double trend = recentCount > 0 && previousCount > 0
                    ? recentSum / recentCount - previousSum / previousCount : 0;

            Map<String, Object> kpis = new LinkedHashMap<>();
            kpis.put("totalSchools", schools);
            kpis.put("totalStudents", students);
            kpis.put("networkAverage", round(average, 1));
            kpis.put("networkAverageTrend", round(trend, 1));
            kpis.put("studentsAtRisk", riskStudents.size());
            kpis.put("criticalAlerts", criticalStudents.size());
            kpis.put("teacherEngagement", teachers > 0 ? Math.round(100.0 * activeTeachers / teachers) : 0);

            List<Map<String, Object>> sortedAlerts = alerts.stream()
                    .sorted(Comparator.comparingDouble((Map<String, Object> a) -> (double) a.get("probability"))
                            .reversed())
                    .limit(MAX_ALERTS)
                    .toList();

            List<String> columns = heatmap.values().stream()
                    .flatMap(row -> row.keySet().stream()).distinct().sorted().toList();
            List<Map<String, Object>> rows = new ArrayList<>();
            heatmap.forEach((label, bySchool) -> {
                List<Double> scores = new ArrayList<>();
                for (String column : columns) {
                    scores.add(bySchool.get(column));
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("label", label);
                row.put("scores", scores);
                rows.add(row);
            });
            Map<String, Object> heatmapData = new LinkedHashMap<>();
            heatmapData.put("columns", columns);
            heatmapData.put("rows", rows);

            Map<String, Object> metrics = new LinkedHashMap<>();
            metrics.put("kpis", kpis);
            metrics.put("alerts", sortedAlerts);
            metrics.put("heatmap", heatmapData);
            metrics.put("engagement", engagement);
            return metrics;
        }
    }
}
