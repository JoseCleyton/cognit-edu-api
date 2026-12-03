package com.cognit.edu.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Development-only school data so the demo teacher has a class, subject and students for the attendance sheet. */
@Component
@Order(3)
@ConditionalOnProperty(name = "app.bootstrap.demo-users.enabled", havingValue = "true")
public class DemoAcademicSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoAcademicSeeder.class);
    private static final String SCHEMA = "demo_escola_a";
    private static final String SCHOOL_ID = "11111111-0000-0000-0000-00000000000a";
    private static final String CLASS_ID = "22222222-0000-0000-0000-00000000000a";
    private static final String SUBJECT_ID = "44444444-0000-0000-0000-00000000000a";
    private static final String TEACHER_ID = "55555555-0000-0000-0000-00000000000a";

    private final JdbcTemplate jdbcTemplate;

    public DemoAcademicSeeder(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        jdbcTemplate.update("""
                INSERT INTO %s.school (id, name, active) VALUES (?::uuid, 'Escola Aurora', TRUE)
                ON CONFLICT DO NOTHING""".formatted(SCHEMA), SCHOOL_ID);
        jdbcTemplate.update("""
                INSERT INTO %s.school_class (id, name, academic_year, school_id)
                VALUES (?::uuid, '8 Ano B', extract(year from current_date)::int, ?::uuid)
                ON CONFLICT DO NOTHING""".formatted(SCHEMA), CLASS_ID, SCHOOL_ID);
        jdbcTemplate.update("""
                INSERT INTO %s.subject (id, name, school_id) VALUES (?::uuid, 'Matematica', ?::uuid)
                ON CONFLICT DO NOTHING""".formatted(SCHEMA), SUBJECT_ID, SCHOOL_ID);
        jdbcTemplate.update("""
                INSERT INTO %s.teacher (id, name, email, school_id, school_class_id, subject_id)
                VALUES (?::uuid, 'Demo Teacher', 'professor@demo.cognitedu.local', ?::uuid, ?::uuid, ?::uuid)
                ON CONFLICT DO NOTHING""".formatted(SCHEMA), TEACHER_ID, SCHOOL_ID, CLASS_ID, SUBJECT_ID);

        String[][] students = {
            {"33333333-0000-0000-0000-00000000000a", "Lucas Andrade", "A1"},
            {"33333333-0000-0000-0000-00000000001a", "Maria Souza", "A2"},
            {"33333333-0000-0000-0000-00000000002a", "Rafael Costa", "A3"},
            {"33333333-0000-0000-0000-00000000003a", "Isabela Ramos", "A4"},
        };
        for (String[] student : students) {
            jdbcTemplate.update("""
                    INSERT INTO %s.student (id, name, registration_number, class_id)
                    VALUES (?::uuid, ?, ?, ?::uuid) ON CONFLICT DO NOTHING""".formatted(SCHEMA),
                    student[0], student[1], student[2], CLASS_ID);
        }
        jdbcTemplate.update("""
                UPDATE %s.student SET email = 'aluno@demo.cognitedu.local'
                WHERE id = '33333333-0000-0000-0000-00000000000a'::uuid AND email IS NULL""".formatted(SCHEMA));
        log.warn("Development demo school data ensured in schema {}.", SCHEMA);
    }
}
