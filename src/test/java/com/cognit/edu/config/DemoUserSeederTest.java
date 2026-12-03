package com.cognit.edu.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class DemoUserSeederTest {

    @Test
    void seedsOneAccountForEveryAccessRoleWithBCryptPassword() {
        RecordingJdbcTemplate jdbcTemplate = new RecordingJdbcTemplate();
        BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
        String password = "LocalDemo#2026";
        DemoUserSeeder seeder = new DemoUserSeeder(jdbcTemplate, passwordEncoder, password);

        seeder.run();

        assertEquals(
                Set.of("MASTER_ADMIN", "GESTOR", "PROFESSOR", "ALUNO", "SECRETARIO"),
                jdbcTemplate.users.stream()
                        .map(values -> (String) values[4])
                        .collect(Collectors.toSet()));
        assertTrue(jdbcTemplate.users.stream()
                .allMatch(values -> passwordEncoder.matches(password, (String) values[2])));
    }

    private static class RecordingJdbcTemplate extends JdbcTemplate {

        private final List<Object[]> users = new ArrayList<>();

        @Override
        public int update(String sql, Object... args) {
            if (sql.contains("INSERT INTO cognitedu_master.app_user")) {
                users.add(args);
            }
            return 1;
        }
    }
}
