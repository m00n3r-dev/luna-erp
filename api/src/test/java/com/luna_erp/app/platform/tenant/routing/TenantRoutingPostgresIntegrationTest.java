package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.JooqTenantRegistryRepository;
import com.luna_erp.app.platform.tenant.ProvisioningState;
import com.luna_erp.app.platform.tenant.TenantDatabaseManager;
import com.luna_erp.app.platform.tenant.TenantNotFoundException;
import com.luna_erp.app.platform.tenant.TenantProvisioningService;
import com.luna_erp.app.platform.tenant.TenantRecord;
import com.luna_erp.app.platform.tenant.TenantRegistryService;
import com.luna_erp.app.platform.tenant.TenantStatus;
import com.luna_erp.app.platform.tenant.TenantUnavailableException;
import org.flywaydb.core.Flyway;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Two-tenant isolation test (roadmap P5-002 verification): two tenants are
 * provisioned on one PostgreSQL server (Testcontainers), and every query
 * through the routed {@link org.jooq.ConnectionProvider} lands in the bound
 * tenant's database only. Also proves rejection happens before any connection
 * opens (no context, unknown, disabled). Order matters — steps mutate shared
 * server state, so methods run in declared order.
 */
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TenantRoutingPostgresIntegrationTest {

    private static final String CONTROL_DB = "luna_control";
    private static final String CONTROL_USER = "luna";
    private static final String CONTROL_PASSWORD = "integration-only-password";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.6")
            .withDatabaseName(CONTROL_DB)
            .withUsername(CONTROL_USER)
            .withPassword(CONTROL_PASSWORD);

    private static final UUID TENANT_A_ID = UUID.fromString(
            "f1a7e100-0000-4000-8000-00000000000a");
    private static final UUID TENANT_B_ID = UUID.fromString(
            "f1a7e100-0000-4000-8000-00000000000b");
    private static final UUID UNKNOWN_ID = UUID.fromString(
            "f1a7e100-0000-4000-8000-0000000000ff");

    private static String jdbcUrl() {
        return "jdbc:postgresql://localhost:" + POSTGRES.getMappedPort(5432) + "/%s";
    }

    private static JooqTenantRegistryRepository controlRepository() {
        return new JooqTenantRegistryRepository(DSL.using(controlDslContext(), SQLDialect.POSTGRES));
    }

    /**
     * The repository is production-wired to the named control context; tests
     * hand-build an equivalent context over the container datasource.
     */
    private static javax.sql.DataSource controlDataSource() {
        return new org.springframework.jdbc.datasource.DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD);
    }

    private static org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy
            controlDslContext() {
        return new org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy(
                controlDataSource());
    }

    private static TenantDatabaseManager databaseManager() {
        return new TenantDatabaseManager(
                controlDataSource(), jdbcUrl(), CONTROL_USER, CONTROL_PASSWORD,
                "classpath:db/migration/tenant");
    }

    private static TenantRoutingConnectionProvider routingProvider() {
        return new TenantRoutingConnectionProvider(
                new TenantRegistryService(controlRepository())::requireUsable,
                jdbcUrl(), CONTROL_USER, CONTROL_PASSWORD);
    }

    /** Routed jOOQ context over the provider — the production shape. */
    private static DSLContext routedDsl() {
        return DSL.using(routingProvider(), SQLDialect.POSTGRES);
    }

    private static void migrateControlPlane() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD)
                .locations("classpath:db/migration/control")
                .load()
                .migrate();
    }

    private static void registerTenant(UUID tenantId, String databaseReference) {
        controlRepository().create(new TenantRecord(
                tenantId, TenantStatus.PROVISIONING, databaseReference,
                ProvisioningState.PENDING, null,
                OffsetDateTime.now(ZoneOffset.UTC), null));
    }

    /** Marks a registry tenant disabled (as TenantRegistryService.disable would). */
    private static void disableTenant(UUID tenantId) {
        TenantRecord tenant = controlRepository().findById(tenantId).orElseThrow();
        controlRepository().update(new TenantRecord(
                tenant.tenantId(), TenantStatus.DISABLED, tenant.databaseReference(),
                tenant.provisioningState(), tenant.migrationVersion(),
                tenant.createdAt(), OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @Test
    @Order(1)
    void provisionsTwoTenantsAndRoutesEachQueryToItsOwnDatabase() throws Exception {
        migrateControlPlane();
        registerTenant(TENANT_A_ID, "secret-ref/alpha");
        registerTenant(TENANT_B_ID, "secret-ref/beta");
        new TenantProvisioningService(controlRepository(), databaseManager())
                .provision(TENANT_A_ID);
        new TenantProvisioningService(controlRepository(), databaseManager())
                .provision(TENANT_B_ID);

        // Each tenant writes a distinct marker row into its own database via
        // the routed context under its bound tenant context.
        TenantContext.runWith(TENANT_A_ID, () ->
                routedDsl().execute("CREATE TABLE current_tenant_probe ("
                        + "id integer PRIMARY KEY, tenant_label text NOT NULL)"));
        TenantContext.runWith(TENANT_B_ID, () ->
                routedDsl().execute("CREATE TABLE current_tenant_probe ("
                        + "id integer PRIMARY KEY, tenant_label text NOT NULL)"));
        TenantContext.runWith(TENANT_A_ID, () ->
                routedDsl().execute("INSERT INTO current_tenant_probe VALUES (1, 'tenant-a')"));
        TenantContext.runWith(TENANT_B_ID, () ->
                routedDsl().execute("INSERT INTO current_tenant_probe VALUES (1, 'tenant-b')"));

        // A query routed under tenant A's context sees only tenant A's data.
        String labelSeenByA = TenantContext.runWithReturning(TENANT_A_ID, () ->
                routedDsl().fetchOne("SELECT tenant_label FROM current_tenant_probe")
                        .get(0, String.class));
        assertThat(labelSeenByA).isEqualTo("tenant-a");

        // The same query under tenant B's context sees only tenant B's data —
        // the databases are physically separate, never shared.
        String labelSeenByB = TenantContext.runWithReturning(TENANT_B_ID, () ->
                routedDsl().fetchOne("SELECT tenant_label FROM current_tenant_probe")
                        .get(0, String.class));
        assertThat(labelSeenByB).isEqualTo("tenant-b");

        // Direct cross-check at the server level: the row exists in exactly
        // one database per tenant.
        assertThat(databaseMarkerLabel("luna_tenant_secret_ref_alpha")).isEqualTo("tenant-a");
        assertThat(databaseMarkerLabel("luna_tenant_secret_ref_beta")).isEqualTo("tenant-b");
    }

    @Test
    @Order(2)
    void queryWithoutTenantContextOpensNoConnection() {
        assertThat(TenantContext.isBound()).isFalse();
        assertThatThrownBy(() -> routedDsl().fetchOne("SELECT 1"))
                .isInstanceOf(TenantResolutionException.class);
    }

    @Test
    @Order(3)
    void unknownTenantIsRejectedBeforeAnyConnectionOpens() {
        // The provider validates through the registry before connecting.
        TenantContext.runWith(UNKNOWN_ID, () ->
                assertThatThrownBy(() -> routedDsl().fetchOne("SELECT 1"))
                        .isInstanceOf(TenantNotFoundException.class));
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    @Order(4)
    void disabledTenantIsRejectedBeforeAnyConnectionOpens() {
        disableTenant(TENANT_B_ID);

        TenantContext.runWith(TENANT_B_ID, () ->
                assertThatThrownBy(() -> routedDsl().fetchOne("SELECT 1"))
                        .isInstanceOf(TenantUnavailableException.class));
        assertThat(TenantContext.isBound()).isFalse();
    }

    private String databaseMarkerLabel(String databaseName) throws Exception {
        try (var connection = java.sql.DriverManager.getConnection(
                jdbcUrl().formatted(databaseName), CONTROL_USER, CONTROL_PASSWORD);
             var statement = connection.createStatement();
             var resultSet = statement.executeQuery(
                     "SELECT tenant_label FROM current_tenant_probe WHERE id = 1")) {
            resultSet.next();
            return resultSet.getString("tenant_label");
        }
    }
}
