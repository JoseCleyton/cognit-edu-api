package com.cognit.edu.config;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Order(0)
@ConditionalOnProperty(name = "app.bootstrap.demo-users.enabled", havingValue = "true")
public class DemoUserSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);
    private static final UUID NETWORK_ID = UUID.fromString("6d9fc012-7925-4c72-96f6-fd8773361200");
    private static final UUID SCHOOL_A_ID = UUID.fromString("6d9fc012-7925-4c72-96f6-fd8773361201");
    private static final UUID SCHOOL_B_ID = UUID.fromString("6d9fc012-7925-4c72-96f6-fd8773361202");

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final String demoPassword;

    public DemoUserSeeder(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            @Value("${app.bootstrap.demo-users.password:}") String demoPassword) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.demoPassword = demoPassword;
    }

    @Override
    public void run(String... args) {
        if (demoPassword.getBytes(StandardCharsets.UTF_8).length < 12
                || demoPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException(
                    "DEMO_USERS_PASSWORD must be between 12 and 72 UTF-8 bytes when demo users are enabled");
        }

        jdbcTemplate.update("""
                INSERT INTO cognitedu_master.network (id, name, active)
                VALUES (?, 'CognitEdu Demo Network', TRUE)
                ON CONFLICT (id) DO NOTHING
                """, NETWORK_ID);
        insertTenant(SCHOOL_A_ID, "demo_escola_a", "Demo School A");
        insertTenant(SCHOOL_B_ID, "demo_escola_b", "Demo School B");

        String passwordHash = passwordEncoder.encode(demoPassword);
        List<DemoUser> users = List.of(
                new DemoUser("master.admin@cognitedu.local", "Demo Master Admin", "MASTER_ADMIN", null, null),
                new DemoUser("gestor@demo.cognitedu.local", "Demo Network Manager", "GESTOR", NETWORK_ID, null),
                new DemoUser("professor@demo.cognitedu.local", "Demo Teacher", "PROFESSOR", NETWORK_ID, SCHOOL_A_ID),
                new DemoUser("aluno@demo.cognitedu.local", "Demo Student", "ALUNO", NETWORK_ID, SCHOOL_A_ID),
                new DemoUser("secretario@demo.cognitedu.local", "Demo Secretary", "SECRETARIO", NETWORK_ID, SCHOOL_A_ID));

        for (DemoUser user : users) {
            jdbcTemplate.update("""
                    INSERT INTO cognitedu_master.app_user
                        (id, email, password_hash, full_name, role, active, network_id, tenant_id)
                    VALUES (?, ?, ?, ?, ?, TRUE, ?, ?)
                    ON CONFLICT (email) DO NOTHING
                    """,
                    UUID.nameUUIDFromBytes(user.email().getBytes(StandardCharsets.UTF_8)),
                    user.email(),
                    passwordHash,
                    user.fullName(),
                    user.role(),
                    user.networkId(),
                    user.tenantId());
        }
        log.warn("Development demo accounts ensured; do not enable this seeder in production.");
    }

    private void insertTenant(UUID id, String schemaName, String name) {
        jdbcTemplate.update("""
                INSERT INTO cognitedu_master.tenant (id, schema_name, name, active, network_id)
                VALUES (?, ?, ?, TRUE, ?)
                ON CONFLICT (id) DO NOTHING
                """, id, schemaName, name, NETWORK_ID);
    }

    private record DemoUser(
            String email,
            String fullName,
            String role,
            UUID networkId,
            UUID tenantId) {
    }
}
