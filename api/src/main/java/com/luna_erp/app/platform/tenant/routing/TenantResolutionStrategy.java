package com.luna_erp.app.platform.tenant.routing;

import java.util.Optional;
import java.util.UUID;

/**
 * One trusted source of tenant identity (architecture decisions §7:
 * "Resolve tenant only from a trusted authenticated claim or server-controlled
 * host mapping"). Implementations derive the candidate tenant ID from inputs
 * the server controls or has authenticated — never from arbitrary
 * client-supplied database names or URLs.
 *
 * <p>A strategy that cannot determine a tenant from its inputs declines by
 * returning {@link Optional#empty()}; declining is not an error. Rejecting
 * unresolvable requests is the {@link TenantResolver}'s job, after all
 * strategies had their chance.</p>
 */
public interface TenantResolutionStrategy {

    /**
     * Returns the candidate tenant ID from this strategy's trusted inputs, or
     * empty when the inputs carry no tenant signal.
     */
    Optional<UUID> resolveTenantId();
}
