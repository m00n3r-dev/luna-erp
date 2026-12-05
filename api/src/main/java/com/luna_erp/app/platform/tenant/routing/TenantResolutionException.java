package com.luna_erp.app.platform.tenant.routing;

/**
 * The current request carried no trusted tenant signal, or the resolved
 * tenant is missing, unknown, disabled, or not usable — the request is
 * rejected before any tenant database connection is opened
 * (architecture decisions §7; roadmap P5-001 acceptance).
 */
public class TenantResolutionException extends RuntimeException {

    public TenantResolutionException() {
        super("No usable tenant could be resolved for the current request");
    }

    public TenantResolutionException(String message) {
        super(message);
    }
}
