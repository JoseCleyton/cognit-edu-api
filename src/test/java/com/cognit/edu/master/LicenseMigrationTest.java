package com.cognit.edu.master;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LicenseMigrationTest {

    @Test
    void migratesExistingNetworksOnceAndEnforcesLicenseScope() throws Exception {
        String url = System.getenv("LICENSE_TEST_DB_URL");
        assumeTrue(url != null && !url.isBlank(), "Set LICENSE_TEST_DB_URL to run PostgreSQL migration tests");
        String user = System.getenv("LICENSE_TEST_DB_USER");
        String password = System.getenv("LICENSE_TEST_DB_PASSWORD");
        assumeTrue(user != null && password != null, "Set LICENSE_TEST_DB_USER and LICENSE_TEST_DB_PASSWORD");

        String schema = "license_test_" + UUID.randomUUID().toString().replace("-", "");
        String script = Files.readString(Path.of("docker", "postgres", "init", "03-license-foundation.sql"))
                .replace("cognitedu_master", schema)
                .replace("BEGIN;", "")
                .replace("COMMIT;", "");
        String network = UUID.randomUUID().toString();
        String laterNetwork = UUID.randomUUID().toString();
        String tenant = UUID.randomUUID().toString();

        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE SCHEMA " + schema);
                statement.execute("CREATE TABLE " + schema + ".network (id uuid PRIMARY KEY)");
                statement.execute("CREATE TABLE " + schema + ".tenant (id uuid PRIMARY KEY)");
                statement.execute("INSERT INTO " + schema + ".network VALUES ('" + network + "')");
                statement.execute("INSERT INTO " + schema + ".tenant VALUES ('" + tenant + "')");
                statement.execute(script);
                assertEquals(1, count(statement, schema));
                statement.execute("INSERT INTO " + schema + ".network VALUES ('" + laterNetwork + "')");
                statement.execute(script);
                assertEquals(1, count(statement, schema));

                statement.execute("UPDATE " + schema + ".license SET status = 'CANCELLED' WHERE network_id = '"
                        + network + "'");
                statement.execute("INSERT INTO " + schema + ".license (id, license_type, status, network_id) VALUES "
                        + "(gen_random_uuid(), 'NETWORK', 'ACTIVE', '" + network + "')");
                statement.execute("INSERT INTO " + schema + ".license (id, license_type, status, tenant_id) VALUES "
                        + "(gen_random_uuid(), 'SCHOOL', 'ACTIVE', '" + tenant + "')");
                assertEquals(3, count(statement, schema));
                statement.execute(script);
                assertEquals(3, count(statement, schema));
                assertRejected(connection, statement, "INSERT INTO " + schema
                        + ".license (id, status, tenant_id) VALUES (gen_random_uuid(), 'PROVISIONAL', '" + tenant + "')");
                assertRejected(connection, statement, "INSERT INTO " + schema
                        + ".license (id, license_type, status, tenant_id) VALUES "
                        + "(gen_random_uuid(), 'INDIVIDUAL', 'ACTIVE', '" + tenant + "')");
                assertRejected(connection, statement, "INSERT INTO " + schema
                        + ".license (id, license_type, status, tenant_id) VALUES "
                        + "(gen_random_uuid(), 'NETWORK', 'ACTIVE', '" + tenant + "')");
                assertRejected(connection, statement, "INSERT INTO " + schema
                        + ".license (id, license_type, status, network_id) VALUES "
                        + "(gen_random_uuid(), 'UNKNOWN', 'ACTIVE', '" + laterNetwork + "')");
            } finally {
                connection.rollback();
            }
        }
    }

    private static int count(Statement statement, String schema) throws SQLException {
        try (var result = statement.executeQuery("SELECT count(*) FROM " + schema + ".license")) {
            result.next();
            return result.getInt(1);
        }
    }

    private static void assertRejected(Connection connection, Statement statement, String sql) throws SQLException {
        Savepoint savepoint = connection.setSavepoint();
        assertThrows(SQLException.class, () -> statement.execute(sql));
        connection.rollback(savepoint);
    }
}
