package com.luna_erp.app.platform.tenant;

import java.util.UUID;

public class TenantUnavailableException extends RuntimeException {

    public TenantUnavailableException(
            UUID tenantId,
            TenantStatus status,
            ProvisioningState provisioningState) {
        super("Tenant is not usable: " + tenantId
                + " status=" + status
                + " provisioningState=" + provisioningState);
    }
}
