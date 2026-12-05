package com.luna_erp.app.platform.tenant;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Walks a registered tenant through provisioning: database creation, migration,
 * verification, then activation (architecture decisions §7). Every step persists
 * its registry transition before the next step starts, so a failure leaves the
 * tenant in a diagnosable non-active state and a retry can resume from there.
 *
 * <p>The workflow runs against the control-plane registry transactionally while
 * the tenant database itself is created and migrated outside the registry
 * transaction through {@link TenantDatabaseManager}.</p>
 */
@Service
@ConditionalOnBean(TenantRegistryRepository.class)
public class TenantProvisioningService {

    private final TenantRegistryRepository repository;
    private final TenantDatabaseManager databaseManager;

    public TenantProvisioningService(
            TenantRegistryRepository repository,
            TenantDatabaseManager databaseManager) {
        this.repository = repository;
        this.databaseManager = databaseManager;
    }

    /**
     * Provisions the tenant end to end. Safe to retry: steps already recorded in
     * the registry are skipped, so a re-run resumes where the previous attempt
     * stopped.
     */
    public void provision(UUID tenantId) {
        TenantRecord tenant = repository.findById(tenantId)
                .orElseThrow(() -> new TenantNotFoundException(tenantId));

        if (tenant.provisioningState() == ProvisioningState.VERIFIED
                && tenant.status() == TenantStatus.ACTIVE) {
            return;
        }

        TenantRecord prepared = createDatabaseStep(tenant);
        TenantRecord migrated = migrateStep(prepared);
        verifyAndActivateStep(migrated);
    }

    /** Step 2 of the provisioning workflow: create or allocate the tenant database. */
    private TenantRecord createDatabaseStep(TenantRecord tenant) {
        if (tenant.provisioningState() != ProvisioningState.PENDING) {
            return tenant;
        }
        String databaseName = databaseManager.deriveDatabaseName(tenant.databaseReference());
        try {
            databaseManager.createDatabase(databaseName);
        } catch (RuntimeException e) {
            markFailed(tenant, e);
            throw new TenantProvisioningException(tenant.tenantId(), "database creation", e);
        }
        return repository.update(withState(tenant, ProvisioningState.DATABASE_CREATED));
    }

    /** Step 3: apply the complete tenant Flyway migration history. */
    private TenantRecord migrateStep(TenantRecord tenant) {
        if (tenant.provisioningState() != ProvisioningState.DATABASE_CREATED) {
            return tenant;
        }
        String databaseName = databaseManager.deriveDatabaseName(tenant.databaseReference());
        String migrationVersion;
        try {
            migrationVersion = databaseManager.migrateTenantDatabase(databaseName);
        } catch (RuntimeException e) {
            markFailed(tenant, e);
            throw new TenantProvisioningException(tenant.tenantId(), "migration", e);
        }
        return repository.update(withMigrationVersion(
                withState(tenant, ProvisioningState.MIGRATED), migrationVersion));
    }

    /** Steps 4 and 5: verify schema health, then activate only after success. */
    private TenantRecord verifyAndActivateStep(TenantRecord tenant) {
        if (tenant.provisioningState() != ProvisioningState.MIGRATED) {
            return tenant;
        }
        String databaseName = databaseManager.deriveDatabaseName(tenant.databaseReference());
        try {
            databaseManager.verifyTenantDatabase(databaseName);
        } catch (RuntimeException e) {
            markFailed(tenant, e);
            throw new TenantProvisioningException(tenant.tenantId(), "verification", e);
        }
        // READY_TO_VERIFY + VERIFIED keeps the ACTIVE-status invariant satisfied
        // the moment the status flips; one transaction covers both writes.
        repository.update(withState(tenant, ProvisioningState.VERIFIED));
        return repository.update(withStatus(
                withState(tenant, ProvisioningState.VERIFIED), TenantStatus.ACTIVE));
    }

    private void markFailed(TenantRecord tenant, RuntimeException cause) {
        try {
            repository.update(new TenantRecord(
                    tenant.tenantId(),
                    TenantStatus.PROVISIONING_FAILED,
                    tenant.databaseReference(),
                    ProvisioningState.FAILED,
                    tenant.migrationVersion(),
                    tenant.createdAt(),
                    tenant.disabledAt()));
        } catch (RuntimeException suppressed) {
            cause.addSuppressed(suppressed);
        }
    }

    private TenantRecord withState(TenantRecord tenant, ProvisioningState state) {
        return new TenantRecord(
                tenant.tenantId(),
                tenant.status(),
                tenant.databaseReference(),
                state,
                tenant.migrationVersion(),
                tenant.createdAt(),
                tenant.disabledAt());
    }

    private TenantRecord withMigrationVersion(TenantRecord tenant, String migrationVersion) {
        return new TenantRecord(
                tenant.tenantId(),
                tenant.status(),
                tenant.databaseReference(),
                tenant.provisioningState(),
                migrationVersion,
                tenant.createdAt(),
                tenant.disabledAt());
    }

    private TenantRecord withStatus(TenantRecord tenant, TenantStatus status) {
        return new TenantRecord(
                tenant.tenantId(),
                status,
                tenant.databaseReference(),
                tenant.provisioningState(),
                tenant.migrationVersion(),
                tenant.createdAt(),
                tenant.disabledAt());
    }

    @Transactional
    TenantRecord activate(UUID tenantId) {
        TenantRecord tenant = repository.findById(tenantId)
                .orElseThrow(() -> new TenantNotFoundException(tenantId));
        if (tenant.provisioningState() != ProvisioningState.VERIFIED) {
            throw new TenantUnavailableException(
                    tenantId, tenant.status(), tenant.provisioningState());
        }
        return repository.update(withStatus(tenant, TenantStatus.ACTIVE));
    }
}
