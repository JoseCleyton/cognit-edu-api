package com.cognit.edu.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class DatabaseInitializerTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final DatabaseInitializer initializer = new DatabaseInitializer(jdbc);

    @Test
    void initializesOnlyRegisteredActiveTenantsAtStartup() {
        when(jdbc.queryForList(
                "SELECT schema_name FROM cognitedu_master.tenant WHERE active = TRUE", String.class))
                .thenReturn(List.of("school_a", "school_b"));

        initializer.run();

        verify(jdbc).execute("CREATE SCHEMA IF NOT EXISTS school_a");
        verify(jdbc).execute("CREATE SCHEMA IF NOT EXISTS school_b");
    }

    @Test
    void initializesOneTenantWithoutQueryingOrTouchingOtherTenants() {
        initializer.initializeTenant("school_new");

        ArgumentCaptor<String> statements = ArgumentCaptor.forClass(String.class);
        verify(jdbc, org.mockito.Mockito.atLeastOnce()).execute(statements.capture());
        List<String> sql = statements.getAllValues();
        assertEquals("CREATE SCHEMA IF NOT EXISTS school_new", sql.get(0));
        assertTrue(sql.stream().anyMatch(statement -> statement.contains("school_new.school_class")));
        assertTrue(sql.stream().anyMatch(statement -> statement.contains("school_new.exam")));
        assertTrue(sql.stream().anyMatch(statement -> statement.contains("school_new.learning_track_item")));
        assertTrue(sql.stream().allMatch(statement -> statement.contains("school_new.")
                || statement.equals("CREATE SCHEMA IF NOT EXISTS school_new")));
        verify(jdbc, never()).queryForList(anyString(), org.mockito.ArgumentMatchers.eq(String.class));
    }

    @Test
    void rejectsInvalidAndReservedSchemaNamesBeforeExecutingSql() {
        for (String schema : List.of("public", "cognitedu_master", "school;drop schema public", "School")) {
            assertThrows(IllegalStateException.class, () -> initializer.initializeTenant(schema));
        }
        assertThrows(IllegalStateException.class, () -> initializer.initializeTenant(null));
        verify(jdbc, never()).execute(anyString());
    }

    @Test
    void propagatesDatabaseErrorsToTheCaller() {
        doThrow(new DataAccessResourceFailureException("database unavailable"))
                .when(jdbc).execute("CREATE SCHEMA IF NOT EXISTS school_new");
        assertThrows(DataAccessResourceFailureException.class, () -> initializer.initializeTenant("school_new"));
    }
}
