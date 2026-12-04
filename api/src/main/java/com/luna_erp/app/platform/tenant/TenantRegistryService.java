package com.luna_erp.app.platform.tenant;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@ConditionalOnBean(TenantRegistryRepository.class)
public class TenantRegistryService {

    private final TenantRegistryRepository repository;

    public TenantRegistryService(TenantRegistryRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public TenantRecord register(UUID tenantId, String databaseReference) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId is required");
        }
        if (databaseReference == null || databaseReference.isBlank()) {
            throw new IllegalArgumentException("databaseReference is required");
        }

        return repository.create(new TenantRecord(
                tenantId,
                TenantStatus.PROVISIONING,
                databaseReference,
                ProvisioningState.PENDING,
                null,
                OffsetDateTime.now(ZoneOffset.UTC),
                null));
    }

    @Transactional(readOnly = true)
    public TenantRecord requireUsable(UUID tenantId) {
        TenantRecord tenant = repository.findById(tenantId)
                .orElseThrow(() -> new TenantNotFoundException(tenantId));
        if (!tenant.isUsable()) {
            throw new TenantUnavailableException(tenantId, tenant.status(), tenant.provisioningState());
        }
        return tenant;
    }

    @Transactional
    public TenantRecord disable(UUID tenantId) {
        TenantRecord tenant = repository.findById(tenantId)
                .orElseThrow(() -> new TenantNotFoundException(tenantId));
        return repository.update(new TenantRecord(
                tenant.tenantId(),
                TenantStatus.DISABLED,
                tenant.databaseReference(),
                tenant.provisioningState(),
                tenant.migrationVersion(),
                tenant.createdAt(),
                OffsetDateTime.now(ZoneOffset.UTC)));
    }
}
