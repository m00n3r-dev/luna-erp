package com.luna_erp.app.platform.tenant.routing;

import java.util.UUID;

/**
 * Holds the resolved tenant for the current thread of execution
 * (architecture decisions §7 "Request routing"). The context is bound by
 * {@link TenantResolver} after validation and consumed by
 * {@link TenantRoutingConnectionProvider}; nothing else may set it.
 *
 * <p>Execution boundaries (requests, async work, scheduled jobs, message
 * consumers) must guarantee cleanup on both success and failure paths —
 * use {@link #runWith(UUID, Runnable)} or pair {@link #set(UUID)} with
 * {@link #clear()}. Uncleared contexts would leak one customer's database
 * choice into the next request on a pooled thread.</p>
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {
    }

    /** Binds the tenant for this thread. Callers must guarantee {@link #clear()}. */
    static void set(UUID tenantId) {
        CURRENT_TENANT.set(tenantId);
    }

    /** The tenant bound for this thread, or empty when none is bound. */
    public static UUID currentTenantId() {
        return CURRENT_TENANT.get();
    }

    public static boolean isBound() {
        return CURRENT_TENANT.get() != null;
    }

    /** Removes the binding. Safe to call when nothing is bound. */
    public static void clear() {
        CURRENT_TENANT.remove();
    }

    /**
     * Runs {@code work} with {@code tenantId} bound, restoring the previous
     * binding (or none) afterwards even if {@code work} throws — for nested
     * and async execution boundaries.
     */
    public static void runWith(UUID tenantId, Runnable work) {
        runWithReturning(tenantId, () -> {
            work.run();
            return null;
        });
    }

    /**
     * Same as {@link #runWith(UUID, Runnable)} but returns {@code work}'s
     * result. Binding is restored in a {@code finally} block on both the
     * success and failure paths.
     */
    public static <T> T runWithReturning(UUID tenantId, java.util.function.Supplier<T> work) {
        UUID previous = CURRENT_TENANT.get();
        CURRENT_TENANT.set(tenantId);
        try {
            return work.get();
        } finally {
            if (previous != null) {
                CURRENT_TENANT.set(previous);
            } else {
                CURRENT_TENANT.remove();
            }
        }
    }
}
