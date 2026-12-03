package com.cognit.edu.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class SecretManagerConfigurationTest {

    @Test
    void rootProfileUsesSecretManagerAndNeonUrl() throws Exception {
        String jdbcUrl = "jdbc:postgresql://example.test:5432/db?user=testuser&password=testpassword";
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();

        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test-values", Map.of(
                "sm@NEON_POSTGRES_STRING_CONNECT", jdbcUrl,
                "sm@MERCADO_PAGO_ACCESS_TOKEN", "test-token")));
        loader.load("root", new ClassPathResource("application.yaml"))
                .forEach(environment.getPropertySources()::addLast);

        assertEquals("sm@", environment.getProperty("spring.config.import"));
        assertEquals("gen-lang-client-0141317833",
                environment.getProperty("spring.cloud.gcp.secretmanager.project-id"));
        assertEquals("test-token", environment.getProperty("mercado-pago.access-token"));
        assertEquals(jdbcUrl, environment.getProperty("spring.datasource.url"));
        assertNull(environment.getProperty("spring.datasource.username"));
        assertNull(environment.getProperty("spring.datasource.password"));

        DriverPropertyInfo[] properties = DriverManager.getDriver(jdbcUrl).getPropertyInfo(jdbcUrl, null);
        assertEquals("testuser", propertyValue(properties, "user"));
        assertEquals("testpassword", propertyValue(properties, "password"));
    }

    @Test
    void localProfileUsesDockerDatabaseAndSupportsComposeOverrides() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        MockEnvironment environment = new MockEnvironment();
        loader.load("local", new ClassPathResource("application-local.yaml"))
                .forEach(environment.getPropertySources()::addLast);
        loader.load("root", new ClassPathResource("application.yaml"))
                .forEach(environment.getPropertySources()::addLast);

        assertEquals("jdbc:postgresql://localhost:5432/cognitedu", environment.getProperty("spring.datasource.url"));
        assertEquals("postgres", environment.getProperty("spring.datasource.username"));
        assertEquals("postgres", environment.getProperty("spring.datasource.password"));

        environment.getPropertySources().addFirst(new MapPropertySource("compose-overrides", Map.of(
                "DB_NAME", "testdb", "DB_USER", "testuser", "DB_PASSWORD", "testpassword")));
        assertEquals("jdbc:postgresql://localhost:5432/testdb", environment.getProperty("spring.datasource.url"));
        assertEquals("testuser", environment.getProperty("spring.datasource.username"));
        assertEquals("testpassword", environment.getProperty("spring.datasource.password"));
    }

    private String propertyValue(DriverPropertyInfo[] properties, String name) {
        return Arrays.stream(properties)
                .filter(property -> name.equals(property.name))
                .findFirst()
                .orElseThrow()
                .value;
    }
}
