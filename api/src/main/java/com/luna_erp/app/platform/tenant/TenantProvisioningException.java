package com.luna_erp.app.platform.tenant;

import java.util.UUID;

public class TenantProvisioningException extends RuntimeException {

    public TenantProvisioningException(UUID tenantId, String step, Throwable cause) {
        super("Tenant provisioning failed for " + tenantId + " during " + step, cause);
    }
}
