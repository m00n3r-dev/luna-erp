package com.luna_erp.app.platform.tenant;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/**
 * Creates, migrates, and verifies tenant databases (architecture decisions §6
 * and §7). Database names are derived server-side from the registry's
 * {@code database_reference}; no caller-supplied name or URL is ever used.
 * Tenant connections are built from the control-plane datasource host with
 * credentials injected from configuration; they are never logged.
 */
@Component
@ConditionalOnBean(DataSource.class)
public class TenantDatabaseManager {

    private final DataSource controlDataSource;
    private final String tenantJdbcUrlTemplate;
    private final String tenantUsername;
    private final String tenantPassword;
    private final String tenantMigrationsLocation;

    public TenantDatabaseManager(
            DataSource controlDataSource,
            @Value("${luna.tenant.database.url-template:jdbc:postgresql://localhost:5432/%s}") String tenantJdbcUrlTemplate,
            @Value("${luna.tenant.database.username:${CONTROL_DATABASE_USERNAME:}}") String tenantUsername,
            @Value("${luna.tenant.database.password:${CONTROL_DATABASE_PASSWORD:}}") String tenantPassword,
            @Value("${luna.tenant.database.migrations-location:classpath:db/migration/tenant}") String tenantMigrationsLocation) {
        this.controlDataSource = controlDataSource;
        this.tenantJdbcUrlTemplate = tenantJdbcUrlTemplate;
        this.tenantUsername = tenantUsername;
        this.tenantPassword = tenantPassword;
        this.tenantMigrationsLocation = tenantMigrationsLocation;
    }

    /**
     * Derives the physical tenant database name from the registry's
     * {@code database_reference} (a logical, secret-reference style path such as
     * {@code secret-ref/acme}). The reference is never used as a database name
     * directly; it is reduced to a safe PostgreSQL identifier.
     */
    public String deriveDatabaseName(String databaseReference) {
        if (databaseReference == null || databaseReference.isBlank()) {
            throw new IllegalArgumentException("databaseReference is required");
        }
        String normalized = databaseReference.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_");
        normalized = normalized.replaceAll("^_+", "").replaceAll("_+$", "");
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(
                    "databaseReference cannot be reduced to a database name");
        }
        if (normalized.length() > 63) {
            normalized = normalized.substring(0, 63);
            normalized = normalized.replaceAll("_+$", "");
        }
        return "luna_tenant_" + normalized;
    }

    /** Creates the tenant database if it does not already exist (idempotent). */
    public void createDatabase(String databaseName) {
        requireSafeDatabaseName(databaseName);
        try (Connection connection = controlDataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1 FROM pg_database WHERE datname = '"
                    + databaseName.replace("'", "''") + "'");
            try (ResultSet resultSet = statement.getResultSet()) {
                if (resultSet.next()) {
                    return;
                }
            }
            // databaseName is a server-derived, pattern-validated identifier.
            statement.execute("CREATE DATABASE " + databaseName);
        } catch (SQLException e) {
            throw new IllegalStateException("Tenant database creation failed", e);
        }
    }

    /**
     * Applies the complete tenant migration history and returns the resulting
     * schema version for recording in the control plane.
     */
    public String migrateTenantDatabase(String databaseName) {
        requireSafeDatabaseName(databaseName);
        MigrateResult result = flyway(databaseName).migrate();
        if (!result.success) {
            throw new IllegalStateException(
                    "Tenant migration failed for " + databaseName);
        }
        return result.targetSchemaVersion;
    }

    /** Verifies the migrated tenant schema is healthy enough for activation. */
    public void verifyTenantDatabase(String databaseName) {
        requireSafeDatabaseName(databaseName);
        try (Connection connection = openTenantConnection(databaseName);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT schema_name FROM tenant_schema_info WHERE id = 1")) {
            if (!resultSet.next()) {
                throw new IllegalStateException(
                        "Tenant schema verification failed: baseline row missing in " + databaseName);
            }
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Tenant schema verification failed for " + databaseName, e);
        }
    }

    private Flyway flyway(String databaseName) {
        return Flyway.configure()
                .dataSource(tenantJdbcUrl(databaseName), tenantUsername, tenantPassword)
                .locations(tenantMigrationsLocation)
                .load();
    }

    private Connection openTenantConnection(String databaseName) {
        try {
            return java.sql.DriverManager.getConnection(
                    tenantJdbcUrl(databaseName), tenantUsername, tenantPassword);
        } catch (SQLException e) {
            throw new IllegalStateException("Tenant connection failed for " + databaseName, e);
        }
    }

    private String tenantJdbcUrl(String databaseName) {
        requireSafeDatabaseName(databaseName);
        return String.format(tenantJdbcUrlTemplate, databaseName);
    }

    private static void requireSafeDatabaseName(String databaseName) {
        if (databaseName == null || !databaseName.matches("[a-z][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("Unsafe tenant database name");
        }
    }
}
