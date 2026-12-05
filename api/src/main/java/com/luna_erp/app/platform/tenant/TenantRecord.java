package com.luna_erp.app.platform.tenant;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TenantRecord(
        UUID tenantId,
        TenantStatus status,
        String databaseReference,
        ProvisioningState provisioningState,
        String migrationVersion,
        OffsetDateTime createdAt,
        OffsetDateTime disabledAt) {

    public boolean isUsable() {
        return status == TenantStatus.ACTIVE
                && provisioningState == ProvisioningState.VERIFIED;
    }
}
