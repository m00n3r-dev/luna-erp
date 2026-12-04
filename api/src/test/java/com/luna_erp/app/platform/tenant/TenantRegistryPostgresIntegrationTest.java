package com.luna_erp.app.platform.tenant;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class TenantRegistryPostgresIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.6")
            .withDatabaseName("luna_control")
            .withUsername("luna")
            .withPassword("integration-only-password");

    @Test
    void appliesControlPlaneMigrationToPostgres() throws Exception {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration/control")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             ResultSet resultSet = connection.createStatement().executeQuery(
                     "SELECT column_name FROM information_schema.columns "
                             + "WHERE table_schema = 'public' AND table_name = 'tenant_registry' "
                             + "ORDER BY ordinal_position")) {
            List<String> columns = new java.util.ArrayList<>();
            while (resultSet.next()) {
                columns.add(resultSet.getString("column_name"));
            }

            assertThat(columns).containsExactly(
                    "tenant_id",
                    "status",
                    "database_reference",
                    "provisioning_state",
                    "migration_version",
                    "created_at",
                    "disabled_at");
        }
    }
}
