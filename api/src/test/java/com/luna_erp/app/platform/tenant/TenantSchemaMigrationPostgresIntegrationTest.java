package com.luna_erp.app.platform.tenant;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class TenantSchemaMigrationPostgresIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.6")
            .withDatabaseName("tenant_baseline_test")
            .withUsername("luna")
            .withPassword("integration-only-password");

    private static Flyway tenantFlyway() {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration/tenant")
                .load();
    }

    @Test
    void freshTenantDatabaseReachesCurrentSchema() throws Exception {
        // Runs on a fresh container database: the baseline is the first migration.
        MigrateResult result = tenantFlyway().migrate();

        assertThat(result.migrationsExecuted).isEqualTo(1);
        assertThat(result.targetSchemaVersion).isEqualTo("1");
        assertThat(result.success).isTrue();

        // Re-running migrations on the same database is a no-op.
        MigrateResult second = tenantFlyway().migrate();
        assertThat(second.migrationsExecuted).isZero();

        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT schema_name FROM tenant_schema_info WHERE id = 1")) {
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString("schema_name"))
                        .isEqualTo(POSTGRES.getDatabaseName());
                assertThat(resultSet.next()).isFalse();
            }
        }
    }
}
