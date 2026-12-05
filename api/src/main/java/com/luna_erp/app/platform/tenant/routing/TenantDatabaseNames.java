package com.luna_erp.app.platform.tenant.routing;

import java.util.Locale;

/**
 * Server-side tenant database-name derivation shared by provisioning and
 * routing. Mirrors {@link com.luna_erp.app.platform.tenant.TenantDatabaseManager}
 * derivation exactly: the registry's logical {@code database_reference} is
 * reduced to {@code luna_tenant_<normalized>} and validated as a safe
 * PostgreSQL identifier before any SQL or connection use. Client input never
 * reaches a database name through any other path.
 */
public final class TenantDatabaseNames {

    private TenantDatabaseNames() {
    }

    /** Derives the physical database name from the registry's database reference. */
    public static String derive(String databaseReference) {
        if (databaseReference == null || databaseReference.isBlank()) {
            throw new IllegalArgumentException("databaseReference is required");
        }
        String normalized = databaseReference.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_");
        normalized = normalized.replaceAll("^_+", "").replaceAll("_+$", "");
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(
                    "databaseReference cannot be reduced to a database name");
        }
        if (normalized.length() > 63) {
            normalized = normalized.substring(0, 63);
            normalized = normalized.replaceAll("_+$", "");
        }
        return "luna_tenant_" + normalized;
    }
}
