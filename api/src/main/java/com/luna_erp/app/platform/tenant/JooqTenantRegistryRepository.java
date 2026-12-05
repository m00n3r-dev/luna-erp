package com.luna_erp.app.platform.tenant;

import com.luna_erp.app.platform.persistence.generated.tables.records.TenantRegistryRecord;
import org.jooq.DSLContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

import static com.luna_erp.app.platform.persistence.generated.tables.TenantRegistry.TENANT_REGISTRY;

@Repository
@ConditionalOnBean(DSLContext.class)
public class JooqTenantRegistryRepository implements TenantRegistryRepository {

    private final DSLContext dsl;

    public JooqTenantRegistryRepository(
            @Qualifier("controlDslContext") DSLContext dsl) {
        this.dsl = dsl;
    }

    @Override
    public TenantRecord create(TenantRecord tenant) {
        TenantRegistryRecord record = dsl.newRecord(TENANT_REGISTRY);
        record.setTenantId(tenant.tenantId());
        record.setStatus(tenant.status().name());
        record.setDatabaseReference(tenant.databaseReference());
        record.setProvisioningState(tenant.provisioningState().name());
        record.setMigrationVersion(tenant.migrationVersion());
        record.setCreatedAt(tenant.createdAt());
        record.setDisabledAt(tenant.disabledAt());
        record.store();
        return toDomain(record);
    }

    @Override
    public Optional<TenantRecord> findById(UUID tenantId) {
        return dsl.selectFrom(TENANT_REGISTRY)
                .where(TENANT_REGISTRY.TENANT_ID.eq(tenantId))
                .fetchOptional()
                .map(this::toDomain);
    }

    @Override
    public TenantRecord update(TenantRecord tenant) {
        int updated = dsl.update(TENANT_REGISTRY)
                .set(TENANT_REGISTRY.STATUS, tenant.status().name())
                .set(TENANT_REGISTRY.DATABASE_REFERENCE, tenant.databaseReference())
                .set(TENANT_REGISTRY.PROVISIONING_STATE, tenant.provisioningState().name())
                .set(TENANT_REGISTRY.MIGRATION_VERSION, tenant.migrationVersion())
                .set(TENANT_REGISTRY.DISABLED_AT, tenant.disabledAt())
                .where(TENANT_REGISTRY.TENANT_ID.eq(tenant.tenantId()))
                .execute();
        if (updated != 1) {
            throw new TenantNotFoundException(tenant.tenantId());
        }
        return findById(tenant.tenantId()).orElseThrow(() -> new TenantNotFoundException(tenant.tenantId()));
    }

    private TenantRecord toDomain(TenantRegistryRecord record) {
        return new TenantRecord(
                record.getTenantId(),
                TenantStatus.valueOf(record.getStatus()),
                record.getDatabaseReference(),
                ProvisioningState.valueOf(record.getProvisioningState()),
                record.getMigrationVersion(),
                record.getCreatedAt(),
                record.getDisabledAt());
    }
}
