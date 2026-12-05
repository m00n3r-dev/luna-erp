package com.luna_erp.app.platform.tenant;

import java.util.Optional;
import java.util.UUID;

public interface TenantRegistryRepository {

    TenantRecord create(TenantRecord tenant);

    Optional<TenantRecord> findById(UUID tenantId);

    TenantRecord update(TenantRecord tenant);
}
