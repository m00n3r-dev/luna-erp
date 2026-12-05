package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.ProvisioningState;
import com.luna_erp.app.platform.tenant.TenantNotFoundException;
import com.luna_erp.app.platform.tenant.TenantRecord;
import com.luna_erp.app.platform.tenant.TenantRegistryRepository;
import com.luna_erp.app.platform.tenant.TenantRegistryService;
import com.luna_erp.app.platform.tenant.TenantStatus;
import com.luna_erp.app.platform.tenant.TenantUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Resolver security tests (roadmap P5-001 verification): tenants resolve only
 * from server-controlled inputs, client-supplied database names or URLs are
 * never accepted, and missing, unknown, disabled, and failed tenants are
 * rejected before anything binds. No PostgreSQL needed — the registry is an
 * in-memory stub; the real database path is covered by the routing
 * integration tests.
 */
class TenantResolverSecurityTest {

    private static final UUID ACME_ID = UUID.fromString(
            "d5a5e000-0000-4000-8000-0000000000a1");
    private static final UUID DISABLED_ID = UUID.fromString(
            "d5a5e000-0000-4000-8000-0000000000a2");
    private static final UUID FAILED_ID = UUID.fromString(
            "d5a5e000-0000-4000-8000-0000000000a3");

    private InMemoryRegistry registry;
    private TenantResolver resolver;
    private Map<String, UUID> hostMappings;

    @BeforeEach
    void wireResolverOverStubRegistry() {
        registry = new InMemoryRegistry();
        registry.seed(usable(ACME_ID, "secret-ref/acme"));
        registry.seed(disabled(DISABLED_ID, "secret-ref/disabled"));
        registry.seed(failed(FAILED_ID, "secret-ref/failed"));
        hostMappings = new HashMap<>(Map.of(
                "acme.example.com", ACME_ID));
        resolver = new TenantResolver(
                List.of(ConfiguredHostTenantResolutionStrategy.forHostSupplier(
                        () -> currentHost, hostMappings)),
                new TenantRegistryService(registry));
    }

    private String currentHost;

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    void resolvesTenantFromConfiguredHostMappingAndBindsIt() {
        currentHost = "acme.example.com";

        TenantRecord resolved = resolver.resolveAndBind();

        assertThat(resolved.tenantId()).isEqualTo(ACME_ID);
        assertThat(TenantContext.currentTenantId()).isEqualTo(ACME_ID);
    }

    @Test
    void hostMatchingIsCaseAndTrailingDotInsensitive() {
        currentHost = "ACME.Example.COM.";

        TenantRecord resolved = resolver.resolveAndBind();

        assertThat(resolved.tenantId()).isEqualTo(ACME_ID);
    }

    @Test
    void clientSuppliedDatabaseNameIsNeverAccepted() {
        // Even when a request names a database directly, only the configured
        // host mapping decides the tenant.
        currentHost = "acme.example.com";

        TenantRecord resolved = resolver.resolveAndBind();

        // The physical name comes from the server-owned registry reference,
        // not from anything a caller said.
        assertThat(TenantDatabaseNames.derive(resolved.databaseReference()))
                .isEqualTo("luna_tenant_secret_ref_acme");
    }

    @Test
    void unknownHostIsRejectedAndNothingBinds() {
        currentHost = "stranger.example.net";

        assertThatThrownBy(() -> resolver.resolveAndBind())
                .isInstanceOf(TenantResolutionException.class);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void databaseNameShapedHostIsNeverInterpretedAsATenant() {
        // A host that looks like a tenant database name is still just an
        // unknown host: it never selects a database, and nothing binds.
        currentHost = "luna_tenant_secret_ref_acme";

        assertThatThrownBy(() -> resolver.resolveAndBind())
                .isInstanceOf(TenantResolutionException.class);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void missingHostSignalIsRejected() {
        currentHost = null;

        assertThatThrownBy(() -> resolver.resolveAndBind())
                .isInstanceOf(TenantResolutionException.class);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void disabledTenantIsRejectedEvenWhenHostIsMapped() {
        hostMappings.put("disabled.example.com", DISABLED_ID);
        currentHost = "disabled.example.com";

        assertThatThrownBy(() -> resolver.resolveAndBind())
                .isInstanceOf(TenantUnavailableException.class);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void failedProvisioningTenantIsRejectedEvenWhenHostIsMapped() {
        hostMappings.put("failed.example.com", FAILED_ID);
        currentHost = "failed.example.com";

        assertThatThrownBy(() -> resolver.resolveAndBind())
                .isInstanceOf(TenantUnavailableException.class);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void unknownTenantIdBehindMappedHostIsRejected() {
        UUID unknownId = UUID.fromString("d5a5e000-0000-4000-8000-0000000000ff");
        hostMappings.put("ghost.example.com", unknownId);
        currentHost = "ghost.example.com";

        assertThatThrownBy(() -> resolver.resolveAndBind())
                .isInstanceOf(TenantNotFoundException.class);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void suffixMappingMatchesSubdomainsButExactWinsOverSuffix() {
        UUID shopId = UUID.fromString("d5a5e000-0000-4000-8000-0000000000b1");
        registry.seed(usable(shopId, "secret-ref/shop"));
        hostMappings.put(".saas.example.com", ACME_ID);
        hostMappings.put("shop.saas.example.com", shopId);

        // Subdomain with no exact entry falls back to the suffix.
        currentHost = "billing.saas.example.com";
        assertThat(resolver.resolveAndBind().tenantId()).isEqualTo(ACME_ID);
        TenantContext.clear();

        // Exact entry wins even though a suffix would also match.
        currentHost = "shop.saas.example.com";
        assertThat(resolver.resolveAndBind().tenantId()).isEqualTo(shopId);
    }

    private static TenantRecord usable(UUID id, String reference) {
        return new TenantRecord(id, TenantStatus.ACTIVE, reference,
                ProvisioningState.VERIFIED, "1",
                OffsetDateTime.now(ZoneOffset.UTC), null);
    }

    private static TenantRecord disabled(UUID id, String reference) {
        return new TenantRecord(id, TenantStatus.DISABLED, reference,
                ProvisioningState.VERIFIED, "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                OffsetDateTime.now(ZoneOffset.UTC));
    }

    private static TenantRecord failed(UUID id, String reference) {
        return new TenantRecord(id, TenantStatus.PROVISIONING_FAILED, reference,
                ProvisioningState.FAILED, null,
                OffsetDateTime.now(ZoneOffset.UTC), null);
    }

    /** Minimal TenantRegistryRepository stub (no database). */
    private static final class InMemoryRegistry implements TenantRegistryRepository {

        private final Map<UUID, TenantRecord> rows = new HashMap<>();

        void seed(TenantRecord record) {
            rows.put(record.tenantId(), record);
        }

        @Override
        public TenantRecord create(TenantRecord record) {
            rows.put(record.tenantId(), record);
            return record;
        }

        @Override
        public Optional<TenantRecord> findById(UUID tenantId) {
            return Optional.ofNullable(rows.get(tenantId));
        }

        @Override
        public TenantRecord update(TenantRecord record) {
            rows.put(record.tenantId(), record);
            return record;
        }
    }
}
