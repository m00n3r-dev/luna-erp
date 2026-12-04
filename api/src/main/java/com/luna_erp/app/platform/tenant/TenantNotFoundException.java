package com.luna_erp.app.platform.tenant;

import java.util.UUID;

public class TenantNotFoundException extends RuntimeException {

    public TenantNotFoundException(UUID tenantId) {
        super("Tenant was not found: " + tenantId);
    }
}
