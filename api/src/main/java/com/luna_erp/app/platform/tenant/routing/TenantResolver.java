package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.TenantRecord;
import com.luna_erp.app.platform.tenant.TenantRegistryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Resolves the current request's tenant from trusted sources only
 * (architecture decisions §7) and binds it to {@link TenantContext}.
 *
 * <p>Resolution order: each {@link TenantResolutionStrategy} is asked in turn;
 * the first to produce a candidate wins. The candidate is then validated
 * against the control plane with {@link TenantRegistryService#requireUsable} —
 * missing, unknown, disabled, and failed-provisioning tenants are all
 * rejected here, before any tenant connection is opened. Unresolvable
 * requests are rejected with {@link TenantResolutionException}.</p>
 *
 * <p>Client-supplied database names or URLs are never inputs to this class;
 * the returned record's {@code database_reference} is server-owned data used
 * exclusively by server-side name derivation.</p>
 */
@Service
@ConditionalOnBean(TenantRegistryService.class)
public class TenantResolver {

    private final List<TenantResolutionStrategy> strategies;
    private final TenantRegistryService tenantRegistryService;

    public TenantResolver(List<TenantResolutionStrategy> strategies,
                          TenantRegistryService tenantRegistryService) {
        this.strategies = List.copyOf(strategies);
        this.tenantRegistryService = tenantRegistryService;
    }

    /**
     * Resolves and validates the tenant for the current inputs, binds it to
     * {@link TenantContext}, and returns the usable tenant record. The caller
     * must guarantee {@link TenantContext#clear()} on the completion path.
     */
    public TenantRecord resolveAndBind() {
        Optional<UUID> candidate = strategies.stream()
                .map(TenantResolutionStrategy::resolveTenantId)
                .flatMap(Optional::stream)
                .findFirst();
        UUID tenantId = candidate.orElseThrow(TenantResolutionException::new);
        TenantRecord tenant = tenantRegistryService.requireUsable(tenantId);
        TenantContext.set(tenantId);
        return tenant;
    }
}
