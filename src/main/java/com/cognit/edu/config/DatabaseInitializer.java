package com.cognit.edu.config;

import com.cognit.edu.tenant.TenantContext;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class DatabaseInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseInitializer.class);

    private final JdbcTemplate jdbcTemplate;

    public DatabaseInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        List<String> tenants = jdbcTemplate.queryForList(
                "SELECT schema_name FROM cognitedu_master.tenant WHERE active = TRUE",
                String.class);
        for (String tenant : tenants) {
            initializeTenant(tenant);
        }
    }

    public void initializeTenant(String tenant) {
        try {
            TenantContext.validateTenantId(tenant);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Invalid tenant schema registered in master data", exception);
        }
        jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS " + tenant);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.school (
                    id uuid PRIMARY KEY,
                    name varchar(200) NOT NULL,
                    tax_id varchar(18) UNIQUE,
                    address varchar(300),
                    active boolean NOT NULL
                )""".formatted(tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.principal (
                    id uuid PRIMARY KEY,
                    name varchar(200) NOT NULL,
                    address varchar(300),
                    birth_date date NOT NULL,
                    school_id uuid NOT NULL REFERENCES %s.school(id)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.school_class (
                    id uuid PRIMARY KEY,
                    name varchar(100) NOT NULL,
                    academic_year integer NOT NULL,
                    school_id uuid NOT NULL REFERENCES %s.school(id),
                    UNIQUE (school_id, name, academic_year)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.subject (
                    id uuid PRIMARY KEY,
                    name varchar(100) NOT NULL,
                    school_id uuid NOT NULL REFERENCES %s.school(id),
                    UNIQUE (school_id, name)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.teacher (
                    id uuid PRIMARY KEY,
                    name varchar(200) NOT NULL,
                    address varchar(300),
                    phone varchar(20),
                    school_id uuid NOT NULL REFERENCES %s.school(id),
                    school_class_id uuid REFERENCES %s.school_class(id),
                    subject_id uuid REFERENCES %s.subject(id)
                )""".formatted(tenant, tenant, tenant, tenant));
        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uq_teacher_class_subject
                ON %s.teacher (school_class_id, subject_id)
                WHERE school_class_id IS NOT NULL AND subject_id IS NOT NULL""".formatted(tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.student (
                    id uuid PRIMARY KEY,
                    name varchar(200) NOT NULL,
                    registration_number varchar(50) NOT NULL UNIQUE,
                    email varchar(200),
                    birth_date date,
                    class_id uuid NOT NULL REFERENCES %s.school_class(id)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.assessment (
                    id uuid PRIMARY KEY,
                    title varchar(200) NOT NULL,
                    description varchar(2000),
                    applied_on date NOT NULL,
                    score numeric(5,2) NOT NULL,
                    max_score numeric(5,2) NOT NULL,
                    student_id uuid NOT NULL REFERENCES %s.student(id),
                    class_id uuid NOT NULL REFERENCES %s.school_class(id)
                )""".formatted(tenant, tenant, tenant));
        jdbcTemplate.execute("ALTER TABLE %s.teacher ADD COLUMN IF NOT EXISTS email varchar(200)".formatted(tenant));
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_teacher_email ON %s.teacher (lower(email))"
                .formatted(tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.school_calendar_year (
                    id uuid PRIMARY KEY,
                    school_id uuid NOT NULL REFERENCES %s.school(id),
                    calendar_year integer NOT NULL,
                    UNIQUE (school_id, calendar_year)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.school_calendar_day (
                    id uuid PRIMARY KEY,
                    school_id uuid NOT NULL REFERENCES %s.school(id),
                    day date NOT NULL,
                    kind varchar(30) NOT NULL,
                    description varchar(200) NOT NULL,
                    UNIQUE (school_id, day)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.attendance_session (
                    id uuid PRIMARY KEY,
                    class_id uuid NOT NULL REFERENCES %s.school_class(id),
                    subject_id uuid NOT NULL REFERENCES %s.subject(id),
                    teacher_id uuid NOT NULL REFERENCES %s.teacher(id),
                    session_date date NOT NULL,
                    lesson_number smallint NOT NULL CHECK (lesson_number BETWEEN 1 AND 12),
                    recorded_at timestamptz NOT NULL,
                    UNIQUE (class_id, subject_id, session_date, lesson_number)
                )""".formatted(tenant, tenant, tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.attendance_record (
                    id uuid PRIMARY KEY,
                    session_id uuid NOT NULL REFERENCES %s.attendance_session(id) ON DELETE CASCADE,
                    student_id uuid NOT NULL REFERENCES %s.student(id),
                    present boolean NOT NULL,
                    UNIQUE (session_id, student_id)
                )""".formatted(tenant, tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.exam (
                    id uuid PRIMARY KEY,
                    title varchar(200) NOT NULL,
                    description varchar(2000),
                    applied_on date NOT NULL,
                    max_score numeric(5,2) NOT NULL CHECK (max_score > 0),
                    class_id uuid NOT NULL REFERENCES %s.school_class(id),
                    subject_id uuid NOT NULL REFERENCES %s.subject(id),
                    teacher_id uuid NOT NULL REFERENCES %s.teacher(id),
                    created_at timestamptz NOT NULL
                )""".formatted(tenant, tenant, tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.exam_question (
                    id uuid PRIMARY KEY,
                    exam_id uuid NOT NULL REFERENCES %s.exam(id) ON DELETE CASCADE,
                    position smallint NOT NULL CHECK (position >= 1),
                    descriptor_code varchar(20) NOT NULL,
                    correct_option char(1) NOT NULL CHECK (correct_option IN ('A','B','C','D','E')),
                    statement varchar(500),
                    UNIQUE (exam_id, position)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.exam_answer (
                    id uuid PRIMARY KEY,
                    question_id uuid NOT NULL REFERENCES %s.exam_question(id) ON DELETE CASCADE,
                    student_id uuid NOT NULL REFERENCES %s.student(id),
                    chosen_option char(1) NOT NULL CHECK (chosen_option IN ('A','B','C','D','E')),
                    UNIQUE (question_id, student_id)
                )""".formatted(tenant, tenant, tenant));
        jdbcTemplate.execute("""
                ALTER TABLE %s.assessment
                ADD COLUMN IF NOT EXISTS exam_id uuid REFERENCES %s.exam(id) ON DELETE CASCADE"""
                .formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uq_assessment_exam_student
                ON %s.assessment (exam_id, student_id) WHERE exam_id IS NOT NULL""".formatted(tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.academic_year (
                    id uuid PRIMARY KEY,
                    school_id uuid NOT NULL REFERENCES %s.school(id),
                    year integer NOT NULL,
                    start_date date NOT NULL,
                    end_date date NOT NULL,
                    min_average numeric(4,2) NOT NULL CHECK (min_average BETWEEN 0 AND 10),
                    active boolean NOT NULL,
                    CHECK (end_date > start_date),
                    UNIQUE (school_id, year)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uq_academic_year_active
                ON %s.academic_year (school_id) WHERE active""".formatted(tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.learning_diagnosis (
                    id uuid PRIMARY KEY,
                    exam_id uuid NOT NULL REFERENCES %s.exam(id) ON DELETE CASCADE,
                    data_hash varchar(64) NOT NULL,
                    status varchar(10) NOT NULL CHECK (status IN ('PENDING','READY','FAILED')),
                    model varchar(80),
                    report text,
                    group_members text,
                    error varchar(300),
                    tokens integer,
                    latency_ms integer,
                    created_at timestamptz NOT NULL,
                    generated_at timestamptz,
                    validated_by_teacher boolean NOT NULL DEFAULT FALSE,
                    validated_at timestamptz
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_learning_diagnosis_exam
                ON %s.learning_diagnosis (exam_id, created_at DESC)""".formatted(tenant));
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s.learning_track_item (
                    id uuid PRIMARY KEY,
                    student_id uuid NOT NULL REFERENCES %s.student(id) ON DELETE CASCADE,
                    content_id uuid NOT NULL,
                    descriptor_code varchar(20) NOT NULL,
                    title varchar(200) NOT NULL,
                    type varchar(20) NOT NULL,
                    url varchar(500) NOT NULL,
                    done boolean NOT NULL DEFAULT FALSE,
                    created_at timestamptz NOT NULL,
                    UNIQUE (student_id, content_id)
                )""".formatted(tenant, tenant));
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_student_email ON %s.student (lower(email))""".formatted(tenant));
        log.info("Schema {} garantido.", tenant);
    }
}
