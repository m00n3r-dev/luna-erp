package com.luna_erp.app.platform.tenant.routing;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-controlled host-to-tenant mapping (architecture decisions §7). The
 * mapping lives entirely in configuration ({@code luna.tenant.resolution.host-mappings},
 * e.g. {@code acme.example.com: <tenant-uuid>}); a request's host is matched
 * against it and never interpreted as a database name, reference, or URL.
 *
 * <p>Hosts are normalized (lowercase, trailing dot stripped) before matching.
 * Exact entries win over suffix entries ({@code .example.com: <tenant-uuid>}),
 * so a tenant can own a specific host inside a broader suffix. Unknown hosts
 * decline — rejection happens in the resolver, not here.</p>
 */
public class ConfiguredHostTenantResolutionStrategy implements TenantResolutionStrategy {

    private final HostMappingResolver hostMappingResolver;

    public ConfiguredHostTenantResolutionStrategy(HostMappingResolver hostMappingResolver) {
        this.hostMappingResolver = hostMappingResolver;
    }

    @Override
    public Optional<UUID> resolveTenantId() {
        String host = hostMappingResolver.currentRequestHost();
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }
        return hostMappingResolver.lookupTenantId(normalizeHost(host));
    }

    private static String normalizeHost(String host) {
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * Supplies the request host and performs the configured lookup, kept as an
     * interface so the HTTP layer (a later phase) provides the host without
     * this strategy depending on servlet APIs.
     */
    public interface HostMappingResolver {

        /** The host of the current request, or null outside a request. */
        String currentRequestHost();

        /** Looks the normalized host up in the configured mapping. */
        Optional<UUID> lookupTenantId(String normalizedHost);
    }

    /**
     * Builds the strategy over an explicit host supplier and mapping — the
     * seam used until the web layer exists and for tests. The mapping is
     * consulted on every lookup (keys normalized per lookup), so callers may
     * adjust it between resolutions; production configuration maps never do.
     */
    public static ConfiguredHostTenantResolutionStrategy forHostSupplier(
            java.util.function.Supplier<String> hostSupplier, Map<String, UUID> mappings) {
        return new ConfiguredHostTenantResolutionStrategy(new HostMappingResolver() {
            @Override
            public String currentRequestHost() {
                return hostSupplier.get();
            }

            @Override
            public Optional<UUID> lookupTenantId(String normalizedHost) {
                Optional<UUID> exact = mappings.entrySet().stream()
                        .filter(e -> !normalizedKey(e).startsWith("."))
                        .filter(e -> normalizedKey(e).equals(normalizedHost))
                        .map(Map.Entry::getValue)
                        .findFirst();
                if (exact.isPresent()) {
                    return exact;
                }
                return mappings.entrySet().stream()
                        .filter(e -> normalizedKey(e).startsWith("."))
                        .filter(e -> normalizedHost.equals(normalizedKey(e).substring(1))
                                || normalizedHost.endsWith(normalizedKey(e)))
                        .sorted((a, b) -> Integer.compare(
                                normalizedKey(b).length(), normalizedKey(a).length()))
                        .map(Map.Entry::getValue)
                        .findFirst();
            }
        });
    }

    private static String normalizedKey(Map.Entry<String, UUID> entry) {
        return entry.getKey().trim().toLowerCase(Locale.ROOT);
    }
}
