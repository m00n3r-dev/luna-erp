package com.luna_erp.app.platform.tenant;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provisions a real tenant database against one shared PostgreSQL server
 * (Testcontainers): control-plane migration, database creation, tenant
 * migration, verification, then activation. Order matters — steps mutate shared
 * server state (databases on the same instance), so methods run in declared
 * order, not alphabetically.
 */
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TenantProvisioningPostgresIntegrationTest {

    private static final String CONTROL_DB = "luna_control";
    private static final String CONTROL_USER = "luna";
    private static final String CONTROL_PASSWORD = "integration-only-password";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.6")
            .withDatabaseName(CONTROL_DB)
            .withUsername(CONTROL_USER)
            .withPassword(CONTROL_PASSWORD);

    private static final UUID TENANT_ID = UUID.fromString(
            "c0ffee00-0000-4000-8000-000000000001");

    private static JooqTenantRegistryRepository controlRepository() {
        return new JooqTenantRegistryRepository(org.jooq.impl.DSL.using(
                controlDataSource(), org.jooq.SQLDialect.POSTGRES));
    }

    /** Minimal control-plane DataSource over the container's JDBC URL. */
    private static javax.sql.DataSource controlDataSource() {
        return new org.springframework.jdbc.datasource.DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD);
    }

    private static TenantProvisioningService provisioningService() {
        TenantDatabaseManager manager = new TenantDatabaseManager(
                controlDataSource(),
                "jdbc:postgresql://localhost:" + POSTGRES.getMappedPort(5432) + "/%s",
                CONTROL_USER,
                CONTROL_PASSWORD,
                "classpath:db/migration/tenant");
        return new TenantProvisioningService(controlRepository(), manager);
    }

    private static void migrateControlPlane() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD)
                .locations("classpath:db/migration/control")
                .load()
                .migrate();
    }

    private static void registerTenant() {
        controlRepository().create(new TenantRecord(
                TENANT_ID,
                TenantStatus.PROVISIONING,
                "secret-ref/acme",
                ProvisioningState.PENDING,
                null,
                java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC),
                null));
    }

    private static int tenantDatabaseCount() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT count(*) FROM pg_database WHERE datname = 'luna_tenant_secret_ref_acme'")) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static TenantRecord currentRecord() {
        return controlRepository().findById(TENANT_ID).orElseThrow();
    }

    @Test
    @Order(1)
    void provisionsTenantEndToEndAndActivatesIt() throws Exception {
        migrateControlPlane();
        registerTenant();

        provisioningService().provision(TENANT_ID);

        // The tenant database exists, was migrated, and passes verification.
        assertThat(tenantDatabaseCount()).isEqualTo(1);
        TenantRecord tenant = currentRecord();
        assertThat(tenant.status()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(tenant.provisioningState()).isEqualTo(ProvisioningState.VERIFIED);
        assertThat(tenant.migrationVersion()).isEqualTo("1");
        assertThat(tenant.isUsable()).isTrue();

        // The migrated tenant schema contains the verified baseline row.
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:" + POSTGRES.getMappedPort(5432)
                        + "/luna_tenant_secret_ref_acme",
                CONTROL_USER, CONTROL_PASSWORD);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT schema_name FROM tenant_schema_info WHERE id = 1")) {
            assertThat(resultSet.next()).isTrue();
            assertThat(resultSet.getString("schema_name"))
                    .isEqualTo("luna_tenant_secret_ref_acme");
        }
    }

    @Test
    @Order(2)
    void reProvisioningAnActiveTenantIsANoOp() throws Exception {
        int databasesBefore = tenantDatabaseCount();

        provisioningService().provision(TENANT_ID);

        assertThat(tenantDatabaseCount()).isEqualTo(databasesBefore);
        assertThat(currentRecord().status()).isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    @Order(3)
    void failedMigrationLeavesTenantInactiveAndDiagnosable() {
        UUID tenantId = UUID.fromString("c0ffee00-0000-4000-8000-000000000002");
        JooqTenantRegistryRepository repository = controlRepository();
        repository.create(new TenantRecord(
                tenantId,
                TenantStatus.PROVISIONING,
                "broken-ref/bad",
                ProvisioningState.PENDING,
                null,
                java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC),
                null));

        TenantDatabaseManager manager = new TenantDatabaseManager(
                controlDataSource(),
                // Point tenant migration at a non-existent database host port to
                // force a migration failure without harming other databases.
                "jdbc:postgresql://localhost:1/%s",
                CONTROL_USER,
                CONTROL_PASSWORD,
                "classpath:db/migration/tenant");
        TenantProvisioningService service = new TenantProvisioningService(repository, manager);

        assertThatThrownBy(() -> service.provision(tenantId))
                .isInstanceOf(TenantProvisioningException.class);

        TenantRecord failed = repository.findById(tenantId).orElseThrow();
        assertThat(failed.status()).isEqualTo(TenantStatus.PROVISIONING_FAILED);
        assertThat(failed.provisioningState()).isEqualTo(ProvisioningState.FAILED);
        assertThat(failed.isUsable()).isFalse();
    }
}
