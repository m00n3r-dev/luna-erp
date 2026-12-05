package com.luna_erp.app.platform.persistence;

import com.luna_erp.app.platform.persistence.generated.tables.TenantRegistry;
import com.luna_erp.app.platform.tenant.JooqTenantRegistryRepository;
import com.luna_erp.app.platform.tenant.ProvisioningState;
import com.luna_erp.app.platform.tenant.TenantRecord;
import com.luna_erp.app.platform.tenant.TenantRegistryService;
import com.luna_erp.app.platform.tenant.TenantStatus;
import org.flywaydb.core.Flyway;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static com.luna_erp.app.platform.persistence.generated.tables.TenantRegistry.TENANT_REGISTRY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the P4-002 transaction conventions against real PostgreSQL (no H2):
 * application services own {@code @Transactional} boundaries, and a failure
 * inside a service transaction rolls back every write the service made through
 * a repository, while a successful service transaction commits durably.
 *
 * <p>The Spring wiring mirrors production exactly: a {@link TransactionAwareDataSourceProxy}
 * behind the jOOQ {@link DSLContext} (see {@code JooqConfiguration}), a
 * {@link DataSourceTransactionManager}, and real production classes
 * ({@link TenantRegistryService}, {@link JooqTenantRegistryRepository}) — so the
 * test exercises the same proxy/transaction interaction the app will rely on.
 * Methods run in declared order because each commits distinct rows into the
 * shared container database.</p>
 */
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ServiceTransactionRollbackPostgresIntegrationTest {

    private static final String CONTROL_USER = "luna";
    private static final String CONTROL_PASSWORD = "integration-only-password";

    private static final UUID COMMITTED_TENANT_ID = UUID.fromString(
            "d0a7e510-0000-4000-8000-0000000000c1");
    private static final UUID ROLLED_BACK_TENANT_ID = UUID.fromString(
            "d0a7e510-0000-4000-8000-0000000000c2");

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17.6")
            .withDatabaseName("luna_control")
            .withUsername(CONTROL_USER)
            .withPassword(CONTROL_PASSWORD);

    private static AnnotationConfigApplicationContext springContext;
    private static TenantRegistryService registryService;
    private static ExplodingRegisterService explodingRegisterService;
    private static DSLContext independentDsl;

    /**
     * A service-shaped probe owning a transaction boundary that writes through
     * the real repository and then fails, to prove the boundary actually rolls
     * back. Lives in test code because no production service has a deliberate
     * post-write failure path yet.
     */
    static class ExplodingRegisterService {

        private final JooqTenantRegistryRepository repository;

        ExplodingRegisterService(JooqTenantRegistryRepository repository) {
            this.repository = repository;
        }

        @Transactional
        public void registerThenFail(UUID tenantId, String databaseReference) {
            repository.create(new TenantRecord(
                    tenantId,
                    TenantStatus.PROVISIONING,
                    databaseReference,
                    ProvisioningState.PENDING,
                    null,
                    OffsetDateTime.now(ZoneOffset.UTC),
                    null));
            throw new IllegalStateException("deliberate failure after write");
        }
    }

    /**
     * Mirrors production wiring: JooqConfiguration's
     * {@code TransactionAwareDataSourceProxy} makes jOOQ statements join the
     * Spring-managed transaction; @EnableTransactionManagement proxies the
     * service beans so their {@code @Transactional} boundaries apply.
     */
    @Configuration
    @EnableTransactionManagement
    static class TransactionWiringConfiguration {

        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(
                    POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD);
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        DSLContext dslContext(DataSource dataSource) {
            return DSL.using(new TransactionAwareDataSourceProxy(dataSource), SQLDialect.POSTGRES);
        }

        @Bean
        JooqTenantRegistryRepository tenantRegistryRepository(DSLContext dslContext) {
            return new JooqTenantRegistryRepository(dslContext);
        }

        @Bean
        TenantRegistryService tenantRegistryService(JooqTenantRegistryRepository repository) {
            return new TenantRegistryService(repository);
        }

        @Bean
        ExplodingRegisterService explodingRegisterService(JooqTenantRegistryRepository repository) {
            return new ExplodingRegisterService(repository);
        }
    }

    @BeforeAll
    static void migrateControlPlaneAndStartSpring() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD)
                .locations("classpath:db/migration/control")
                .load()
                .migrate();

        springContext = new AnnotationConfigApplicationContext(TransactionWiringConfiguration.class);
        registryService = springContext.getBean(TenantRegistryService.class);
        explodingRegisterService = springContext.getBean(ExplodingRegisterService.class);

        // An independent, transaction-free session: reads through it prove rows
        // committed (or were rolled back) from outside any Spring transaction.
        independentDsl = DSL.using(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), CONTROL_USER, CONTROL_PASSWORD), SQLDialect.POSTGRES);
    }

    @AfterAll
    static void closeSpring() {
        if (springContext != null) {
            springContext.close();
        }
    }

    @Test
    @Order(1)
    void serviceTransactionCommitsOnSuccess() {
        TenantRecord registered = registryService.register(
                COMMITTED_TENANT_ID, "secret-ref/committed");

        assertThat(registered.tenantId()).isEqualTo(COMMITTED_TENANT_ID);
        assertThat(countRows(COMMITTED_TENANT_ID)).isEqualTo(1);
    }

    @Test
    @Order(2)
    void serviceTransactionRollsBackEveryWriteOnFailure() {
        assertThatThrownBy(() -> explodingRegisterService.registerThenFail(
                ROLLED_BACK_TENANT_ID, "secret-ref/rolled-back"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("deliberate failure after write");

        // The write that happened before the failure is gone: the service-owned
        // boundary rolled it back instead of leaving a half-finished tenant.
        assertThat(countRows(ROLLED_BACK_TENANT_ID)).isZero();
    }

    private static int countRows(UUID tenantId) {
        Integer count = independentDsl.selectCount()
                .from(TENANT_REGISTRY)
                .where(TENANT_REGISTRY.TENANT_ID.eq(tenantId))
                .fetchOne(0, int.class);
        assertThat(count).isNotNull();
        return count;
    }
}
