package com.luna_erp.app.platform.tenant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantProvisioningServiceTest {

    private final TenantRegistryRepository repository = mock(TenantRegistryRepository.class);
    private final TenantDatabaseManager databaseManager = mock(TenantDatabaseManager.class);
    private final TenantProvisioningService service =
            new TenantProvisioningService(repository, databaseManager);

    private UUID tenantId;
    private TenantRecord pending;

    @BeforeEach
    void setUp() {
        tenantId = UUID.randomUUID();
        pending = new TenantRecord(
                tenantId,
                TenantStatus.PROVISIONING,
                "secret-ref/acme",
                ProvisioningState.PENDING,
                null,
                OffsetDateTime.now(ZoneOffset.UTC),
                null);
        when(repository.findById(tenantId)).thenAnswer(i -> Optional.of(pending));
        when(repository.update(any(TenantRecord.class)))
                .thenAnswer(i -> pending = i.getArgument(0));
        when(databaseManager.deriveDatabaseName(anyString())).thenReturn("luna_tenant_acme");
    }

    @Test
    void walksPendingTenantThroughAllSteps() {
        when(databaseManager.migrateTenantDatabase("luna_tenant_acme")).thenReturn("1");

        service.provision(tenantId);

        verify(databaseManager).createDatabase("luna_tenant_acme");
        verify(databaseManager).migrateTenantDatabase("luna_tenant_acme");
        verify(databaseManager).verifyTenantDatabase("luna_tenant_acme");
        assertThat(pending.status()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(pending.provisioningState()).isEqualTo(ProvisioningState.VERIFIED);
        assertThat(pending.migrationVersion()).isEqualTo("1");
    }

    @Test
    void activeVerifiedTenantIsSkipped() {
        pending = new TenantRecord(
                tenantId,
                TenantStatus.ACTIVE,
                "secret-ref/acme",
                ProvisioningState.VERIFIED,
                "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                null);

        service.provision(tenantId);

        verify(databaseManager, never()).createDatabase(anyString());
        verify(databaseManager, never()).migrateTenantDatabase(anyString());
        verify(repository, never()).update(any(TenantRecord.class));
    }

    @Test
    void resumesTenantAlreadyMarkedDatabaseCreated() {
        pending = new TenantRecord(
                tenantId,
                TenantStatus.PROVISIONING,
                "secret-ref/acme",
                ProvisioningState.DATABASE_CREATED,
                null,
                OffsetDateTime.now(ZoneOffset.UTC),
                null);
        when(databaseManager.migrateTenantDatabase("luna_tenant_acme")).thenReturn("1");

        service.provision(tenantId);

        verify(databaseManager, never()).createDatabase(anyString());
        verify(databaseManager).migrateTenantDatabase("luna_tenant_acme");
        verify(databaseManager).verifyTenantDatabase("luna_tenant_acme");
        assertThat(pending.status()).isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void migrationFailureMarksTenantFailedAndNeverActivates() {
        when(databaseManager.migrateTenantDatabase("luna_tenant_acme"))
                .thenThrow(new IllegalStateException("migration blew up"));

        assertThatThrownBy(() -> service.provision(tenantId))
                .isInstanceOf(TenantProvisioningException.class);

        assertThat(pending.status()).isEqualTo(TenantStatus.PROVISIONING_FAILED);
        assertThat(pending.provisioningState()).isEqualTo(ProvisioningState.FAILED);
        verify(databaseManager, never()).verifyTenantDatabase(anyString());
    }

    @Test
    void verificationFailureMarksTenantFailedAndNeverActivates() {
        org.mockito.Mockito.doThrow(new IllegalStateException("verification blew up"))
                .when(databaseManager).verifyTenantDatabase("luna_tenant_acme");

        assertThatThrownBy(() -> service.provision(tenantId))
                .isInstanceOf(TenantProvisioningException.class);

        assertThat(pending.status()).isEqualTo(TenantStatus.PROVISIONING_FAILED);
        assertThat(pending.provisioningState()).isEqualTo(ProvisioningState.FAILED);
    }

    @Test
    void activationRequiresVerifiedState() {
        pending = new TenantRecord(
                tenantId,
                TenantStatus.READY_TO_VERIFY,
                "secret-ref/acme",
                ProvisioningState.MIGRATED,
                "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                null);

        assertThatThrownBy(() -> service.activate(tenantId))
                .isInstanceOf(TenantUnavailableException.class);
    }

    @Test
    void activateActivatesOnlyVerifiedTenant() {
        pending = new TenantRecord(
                tenantId,
                TenantStatus.READY_TO_VERIFY,
                "secret-ref/acme",
                ProvisioningState.VERIFIED,
                "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                null);

        TenantRecord activated = service.activate(tenantId);

        assertThat(activated.status()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(activated.provisioningState()).isEqualTo(ProvisioningState.VERIFIED);
    }

    @Test
    void derivesSafeServerSideDatabaseName() {
        when(repository.findById(tenantId)).thenReturn(Optional.of(pending));
        when(databaseManager.deriveDatabaseName(eq("secret-ref/acme")))
                .thenReturn("luna_tenant_acme");
        when(databaseManager.migrateTenantDatabase(anyString())).thenReturn("1");

        service.provision(tenantId);

        // The physical name comes only from the manager's server-side derivation
        // of the registry reference (once per step), never from client input.
        verify(databaseManager, org.mockito.Mockito.times(3))
                .deriveDatabaseName("secret-ref/acme");
    }
}
