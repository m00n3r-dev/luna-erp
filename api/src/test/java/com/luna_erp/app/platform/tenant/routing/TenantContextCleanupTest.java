package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.ProvisioningState;
import com.luna_erp.app.platform.tenant.TenantRecord;
import com.luna_erp.app.platform.tenant.TenantRegistryRepository;
import com.luna_erp.app.platform.tenant.TenantRegistryService;
import com.luna_erp.app.platform.tenant.TenantStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tenant context cleanup tests (roadmap P5-003 verification): context is
 * cleared after success and after exception at the servlet-filter boundary,
 * nesting restores the previous binding, and parallel execution shows no
 * cross-thread leakage. No database — the filter runs against the real
 * {@link TenantResolver} over an in-memory registry stub.
 */
class TenantContextCleanupTest {

    private static final UUID TENANT_A = UUID.fromString(
            "c3a5e000-0000-4000-8000-0000000000a1");
    private static final UUID TENANT_B = UUID.fromString(
            "c3a5e000-0000-4000-8000-0000000000b2");

    private final InMemoryRegistry registry = new InMemoryRegistry();
    private final Map<String, UUID> hostMappings = new HashMap<>(Map.of(
            "a.example.com", TENANT_A,
            "b.example.com", TENANT_B));

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    /** Filter wired like production: resolver over host mapping + registry. */
    private TenantContextFilter filterFor(String currentHost) {
        TenantResolver resolver = new TenantResolver(
                List.of(ConfiguredHostTenantResolutionStrategy.forHostSupplier(
                        () -> currentHost, hostMappings)),
                new TenantRegistryService(registry));
        return new TenantContextFilter(resolver);
    }

    @Test
    void filterResolvesTenantForTheChainAndClearsItAfterwards() throws Exception {
        registry.seed(usable(TENANT_A));
        TenantContextFilter filter = filterFor("a.example.com");
        RecordingChain chain = new RecordingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.executed).isTrue();
        assertThat(chain.tenantSeenInsideChain).isEqualTo(TENANT_A);
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void filterClearsContextWhenTheChainThrows() {
        registry.seed(usable(TENANT_A));
        TenantContextFilter filter = filterFor("a.example.com");
        RecordingChain chain = new RecordingChain(new IllegalStateException("handler blew up"));

        assertThatThrownBy(() -> filter.doFilter(
                new MockHttpServletRequest(), new MockHttpServletResponse(), chain))
                .isInstanceOf(IllegalStateException.class);
        assertThat(chain.executed).isTrue();
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void filterRejectsRequestWithNoResolvableTenantAndClearsContext() {
        // No host mapping matches: resolution fails, the chain never runs,
        // and nothing stays bound — the request fails closed.
        TenantContextFilter filter = filterFor("stranger.example.net");
        RecordingChain chain = new RecordingChain();

        assertThatThrownBy(() -> filter.doFilter(
                new MockHttpServletRequest(), new MockHttpServletResponse(), chain))
                .isInstanceOf(TenantResolutionException.class);
        assertThat(chain.executed).isFalse();
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void runWithRestoresPreviousBindingOnSuccessAndOnException() {
        TenantContext.runWith(TENANT_A, () ->
                assertThat(TenantContext.currentTenantId()).isEqualTo(TENANT_A));
        assertThat(TenantContext.isBound()).isFalse();

        // Nested scope: the inner binding wins while inside and the outer one
        // is restored after — including when inner work throws.
        assertThatThrownBy(() -> TenantContext.runWith(TENANT_A, () -> {
            assertThatThrownBy(() -> TenantContext.runWith(TENANT_B, () -> {
                throw new IllegalStateException("inner failure");
            })).isInstanceOf(IllegalStateException.class);
            // Inner scope cleaned up even though the inner work threw.
            assertThat(TenantContext.currentTenantId()).isEqualTo(TENANT_A);
            throw new IllegalStateException("outer failure");
        })).isInstanceOf(IllegalStateException.class);
        // Outer scope cleaned up too; nothing survives the boundary.
        assertThat(TenantContext.isBound()).isFalse();
    }

    @Test
    void parallelExecutionShowsNoCrossThreadLeakage() throws Exception {
        registry.seed(usable(TENANT_A));
        registry.seed(usable(TENANT_B));
        int threads = 16;
        int iterations = 200;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Void>> futures = new ArrayList<>();
            CountDownLatch startLine = new CountDownLatch(threads);
            for (int t = 0; t < threads; t++) {
                UUID ownTenant = (t % 2 == 0) ? TENANT_A : TENANT_B;
                futures.add(executor.submit(() -> {
                    startLine.countDown();
                    startLine.await(5, TimeUnit.SECONDS);
                    for (int i = 0; i < iterations; i++) {
                        TenantContext.runWith(ownTenant, () -> {
                            // Yield mid-scope so threads interleave while bound.
                            Thread.yield();
                            UUID seen = TenantContext.currentTenantId();
                            if (!ownTenant.equals(seen)) {
                                throw new AssertionError(
                                        "cross-thread leak: saw " + seen);
                            }
                        });
                        if (TenantContext.isBound()) {
                            throw new AssertionError("binding survived the boundary on "
                                    + Thread.currentThread().getName());
                        }
                    }
                    return null;
                }));
            }
            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
        assertThat(TenantContext.isBound()).isFalse();
    }

    private static TenantRecord usable(UUID id) {
        return new TenantRecord(id, TenantStatus.ACTIVE, "secret-ref/" + id,
                ProvisioningState.VERIFIED, "1",
                OffsetDateTime.now(ZoneOffset.UTC), null);
    }

    /** Records what ran inside the chain; optionally throws to model failures. */
    private static final class RecordingChain implements FilterChain {
        final IllegalStateException failure;
        boolean executed;
        UUID tenantSeenInsideChain;

        RecordingChain() {
            this(null);
        }

        RecordingChain(IllegalStateException failure) {
            this.failure = failure;
        }

        @Override
        public void doFilter(ServletRequest request, ServletResponse response)
                throws IOException, ServletException {
            executed = true;
            tenantSeenInsideChain = TenantContext.currentTenantId();
            if (failure != null) {
                throw failure;
            }
        }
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
