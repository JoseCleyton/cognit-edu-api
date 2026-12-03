package com.cognit.edu.service;

import com.cognit.edu.domain.Teacher;
import com.cognit.edu.tenant.TenantContext;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Partial approval status per student in one class/subject, based on the school's minimum average. */
@Service
public class StudentStatusService {

    public record StudentStatus(UUID studentId, String student, Double average, int gradedExams, String status) {
    }

    public record ClassStatus(double minAverage, List<StudentStatus> students) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final TeacherAssignmentService assignments;
    private final AcademicYearService academicYears;

    public StudentStatusService(
            JdbcTemplate jdbcTemplate, TeacherAssignmentService assignments, AcademicYearService academicYears) {
        this.jdbcTemplate = jdbcTemplate;
        this.assignments = assignments;
        this.academicYears = academicYears;
    }

    public ClassStatus status(String email, UUID classId, UUID subjectId) {
        Teacher teacher = assignments.findAssignment(email, classId, subjectId);
        String schema = TenantContext.getTenantId();
        TenantContext.validateTenantId(schema);
        var year = academicYears.active(teacher.getSchoolClass().getSchool().getId());
        double min = year.map(y -> y.getMinAverage().doubleValue()).orElse(AcademicRules.DEFAULT_MIN_AVERAGE);

        List<StudentStatus> students = jdbcTemplate.query("""
                SELECT st.id, st.name,
                       avg(a.score / NULLIF(a.max_score, 0) * 10) FILTER (
                           WHERE a.max_score > 0 AND e.subject_id = ?
                             AND (?::date IS NULL OR a.applied_on BETWEEN ?::date AND ?::date)) AS average,
                       count(a.id) FILTER (
                           WHERE a.max_score > 0 AND e.subject_id = ?
                             AND (?::date IS NULL OR a.applied_on BETWEEN ?::date AND ?::date)) AS n
                FROM %1$s.student st
                LEFT JOIN %1$s.assessment a ON a.student_id = st.id
                LEFT JOIN %1$s.exam e ON e.id = a.exam_id
                WHERE st.class_id = ?
                GROUP BY st.id, st.name
                ORDER BY st.name
                """.formatted(schema), (rs, row) -> {
            double average = rs.getDouble(3);
            boolean graded = !rs.wasNull();
            return new StudentStatus(UUID.fromString(rs.getString(1)), rs.getString(2),
                    graded ? Math.round(average * 100.0) / 100.0 : null, rs.getInt(4),
                    graded ? AcademicRules.status(average, min) : "SEM_NOTAS");
        },
                subjectId, year.map(y -> java.sql.Date.valueOf(y.getStartDate())).orElse(null),
                year.map(y -> java.sql.Date.valueOf(y.getStartDate())).orElse(null),
                year.map(y -> java.sql.Date.valueOf(y.getEndDate())).orElse(null),
                subjectId, year.map(y -> java.sql.Date.valueOf(y.getStartDate())).orElse(null),
                year.map(y -> java.sql.Date.valueOf(y.getStartDate())).orElse(null),
                year.map(y -> java.sql.Date.valueOf(y.getEndDate())).orElse(null),
                classId);
        return new ClassStatus(min, students);
    }
}
