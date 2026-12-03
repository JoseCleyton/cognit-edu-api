package com.cognit.edu.service;

import com.cognit.edu.domain.dto.StudentPortalDtos.StudentPortal;
import com.cognit.edu.domain.dto.StudentPortalDtos.SubjectGrade;
import com.cognit.edu.domain.dto.StudentPortalDtos.TrailItem;
import com.cognit.edu.domain.dto.StudentPortalDtos.Upcoming;
import com.cognit.edu.service.BnccCatalogService.Descriptor;
import com.cognit.edu.tenant.TenantContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Student portal. The student is always resolved from the authenticated e-mail inside the tenant schema; no
 * student id is ever accepted from the request, so a student can only read and change their own data.
 */
@Service
public class StudentPortalService {

    static final double WEAK_MASTERY = 60.0;
    static final int MAX_WEAK_DESCRIPTORS = 3;
    static final int CONTENTS_PER_DESCRIPTOR = 2;

    private record Me(UUID id, String name, String className, UUID schoolId) {
    }

    private final JdbcTemplate jdbc;
    private final BnccCatalogService catalog;
    private final LearningContentService contents;

    public StudentPortalService(JdbcTemplate jdbc, BnccCatalogService catalog, LearningContentService contents) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.contents = contents;
    }

    public StudentPortal portal(String email) {
        String s = schema();
        Me me = resolve(s, email);
        if (count(s, me.id()) == 0) {
            refreshTrail(s, me);
        }
        return build(s, me);
    }

    public StudentPortal refresh(String email) {
        String s = schema();
        Me me = resolve(s, email);
        refreshTrail(s, me);
        return build(s, me);
    }

    public void markTrailItem(String email, UUID itemId, boolean done) {
        String s = schema();
        Me me = resolve(s, email);
        int updated = jdbc.update("UPDATE %s.learning_track_item SET done = ? WHERE id = ? AND student_id = ?"
                .formatted(s), done, itemId, me.id());
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trail item not found");
        }
    }

    private StudentPortal build(String s, Me me) {
        double minAverage = jdbc.query("""
                SELECT min_average FROM %s.academic_year WHERE school_id = ? AND active""".formatted(s),
                (rs, i) -> rs.getDouble(1), me.schoolId()).stream().findFirst()
                .orElse(AcademicRules.DEFAULT_MIN_AVERAGE);

        Double overall = jdbc.queryForObject("""
                SELECT avg(score * 10 / max_score) FROM %s.assessment WHERE student_id = ? AND max_score > 0"""
                .formatted(s), Double.class, me.id());

        double attendance = jdbc.queryForObject("""
                SELECT coalesce(avg(CASE WHEN present THEN 1.0 ELSE 0.0 END), 0)
                FROM %s.attendance_record WHERE student_id = ?""".formatted(s), Double.class, me.id());

        Map<String, List<double[]>> bySubject = new LinkedHashMap<>();
        jdbc.query("""
                SELECT sb.name, e.applied_on, a.score * 10 / a.max_score AS grade
                FROM %1$s.assessment a
                JOIN %1$s.exam e ON e.id = a.exam_id
                JOIN %1$s.subject sb ON sb.id = e.subject_id
                WHERE a.student_id = ? AND a.max_score > 0
                ORDER BY sb.name, e.applied_on""".formatted(s), rs -> {
            bySubject.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(new double[] {rs.getDouble(3)});
        }, me.id());
        List<SubjectGrade> grades = bySubject.entrySet().stream().map(entry -> {
            List<double[]> values = entry.getValue();
            double average = values.stream().mapToDouble(v -> v[0]).average().orElse(0);
            double previous = values.size() > 1
                    ? values.subList(0, values.size() - 1).stream().mapToDouble(v -> v[0]).average().orElse(average)
                    : average;
            return new SubjectGrade(entry.getKey(), round(average), round(previous));
        }).toList();

        List<TrailItem> trail = jdbc.query("""
                SELECT id, title, type, url, descriptor_code, done FROM %s.learning_track_item
                WHERE student_id = ? ORDER BY created_at, title""".formatted(s),
                (rs, i) -> new TrailItem(rs.getObject("id", UUID.class), rs.getString("title"),
                        rs.getString("type"), rs.getString("url"), rs.getString("descriptor_code"),
                        rs.getBoolean("done")), me.id());

        List<Upcoming> upcoming = jdbc.query("""
                SELECT sb.name, e.title, e.applied_on FROM %1$s.exam e
                JOIN %1$s.subject sb ON sb.id = e.subject_id
                JOIN %1$s.student st ON st.class_id = e.class_id
                WHERE st.id = ? AND e.applied_on >= current_date ORDER BY e.applied_on LIMIT 10""".formatted(s),
                (rs, i) -> new Upcoming(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class)),
                me.id());

        return new StudentPortal(me.name(), me.className(), minAverage, round(overall == null ? 0 : overall),
                Math.round(attendance * 1000) / 1000.0, grades, trail, upcoming);
    }

    /** Recomputes the weak descriptors from the student's own answers and updates the trail. */
    private void refreshTrail(String s, Me me) {
        record Weak(String code, double mastery) {
        }
        List<Weak> weak = jdbc.query("""
                SELECT q.descriptor_code, count(*) AS attempts,
                       count(*) FILTER (WHERE a.chosen_option = q.correct_option) AS hits
                FROM %1$s.exam_answer a JOIN %1$s.exam_question q ON q.id = a.question_id
                WHERE a.student_id = ? GROUP BY q.descriptor_code""".formatted(s),
                (rs, i) -> new Weak(rs.getString(1), rs.getInt(3) * 100.0 / rs.getInt(2)), me.id()).stream()
                .filter(w -> w.mastery() < WEAK_MASTERY)
                .sorted((a, b) -> Double.compare(a.mastery(), b.mastery()))
                .limit(MAX_WEAK_DESCRIPTORS).toList();

        List<String> codes = weak.stream().map(Weak::code).toList();
        if (codes.isEmpty()) {
            jdbc.update("DELETE FROM %s.learning_track_item WHERE student_id = ? AND NOT done".formatted(s), me.id());
            return;
        }
        String placeholders = String.join(",", codes.stream().map(c -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(me.id());
        args.addAll(codes);
        jdbc.update("DELETE FROM %s.learning_track_item WHERE student_id = ? AND NOT done AND descriptor_code NOT IN (%s)"
                .formatted(s, placeholders), args.toArray());

        Map<String, Descriptor> described = catalog.describe(codes);
        for (Weak w : weak) {
            Descriptor descriptor = described.get(w.code());
            if (descriptor == null) {
                continue;
            }
            for (LearningContentService.Content content : contents.recommend(descriptor, CONTENTS_PER_DESCRIPTOR)) {
                jdbc.update("""
                        INSERT INTO %s.learning_track_item
                          (id, student_id, content_id, descriptor_code, title, type, url, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, now()) ON CONFLICT (student_id, content_id) DO NOTHING"""
                        .formatted(s), UUID.randomUUID(), me.id(), content.id(), w.code(), content.title(),
                        content.type(), content.url());
            }
        }
    }

    private Me resolve(String s, String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The token has no e-mail");
        }
        List<Me> found = jdbc.query("""
                SELECT st.id, st.name, c.name, c.school_id FROM %1$s.student st
                JOIN %1$s.school_class c ON c.id = st.class_id WHERE lower(st.email) = lower(?)""".formatted(s),
                (rs, i) -> new Me(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getObject(4, UUID.class)), email);
        if (found.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nenhum aluno vinculado a este e-mail");
        }
        if (found.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mais de um aluno com este e-mail");
        }
        return found.get(0);
    }

    private long count(String s, UUID studentId) {
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM %s.learning_track_item WHERE student_id = ?".formatted(s), Long.class, studentId);
        return total == null ? 0 : total;
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static String schema() {
        String schema = TenantContext.getTenantId();
        TenantContext.validateTenantId(schema);
        return "\"" + schema + "\"";
    }
}
