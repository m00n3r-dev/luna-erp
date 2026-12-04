package com.luna_erp.app.platform.tenant;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantRegistryServiceTest {

    private final TenantRegistryRepository repository = mock(TenantRegistryRepository.class);
    private final TenantRegistryService service = new TenantRegistryService(repository);

    @Test
    void registersTenantAsProvisioning() {
        UUID tenantId = UUID.randomUUID();
        when(repository.create(any(TenantRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TenantRecord tenant = service.register(tenantId, "secret-ref/acme");

        assertThat(tenant.tenantId()).isEqualTo(tenantId);
        assertThat(tenant.status()).isEqualTo(TenantStatus.PROVISIONING);
        assertThat(tenant.provisioningState()).isEqualTo(ProvisioningState.PENDING);
        assertThat(tenant.databaseReference()).isEqualTo("secret-ref/acme");
        assertThat(tenant.createdAt()).isNotNull();
    }

    @Test
    void rejectsBlankDatabaseReference() {
        assertThatThrownBy(() -> service.register(UUID.randomUUID(), " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("databaseReference is required");
    }

    @Test
    void rejectsUnknownTenant() {
        UUID tenantId = UUID.randomUUID();
        when(repository.findById(tenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireUsable(tenantId))
                .isInstanceOf(TenantNotFoundException.class);
    }

    @Test
    void rejectsTenantThatIsNotVerifiedAndActive() {
        UUID tenantId = UUID.randomUUID();
        TenantRecord tenant = new TenantRecord(
                tenantId,
                TenantStatus.READY_TO_VERIFY,
                "secret-ref/acme",
                ProvisioningState.MIGRATED,
                "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                null);
        when(repository.findById(tenantId)).thenReturn(Optional.of(tenant));

        assertThatThrownBy(() -> service.requireUsable(tenantId))
                .isInstanceOf(TenantUnavailableException.class);
    }

    @Test
    void returnsVerifiedActiveTenant() {
        UUID tenantId = UUID.randomUUID();
        TenantRecord tenant = new TenantRecord(
                tenantId,
                TenantStatus.ACTIVE,
                "secret-ref/acme",
                ProvisioningState.VERIFIED,
                "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                null);
        when(repository.findById(tenantId)).thenReturn(Optional.of(tenant));

        assertThat(service.requireUsable(tenantId)).isEqualTo(tenant);
    }

    @Test
    void disablesTenantWithTimestamp() {
        UUID tenantId = UUID.randomUUID();
        TenantRecord tenant = new TenantRecord(
                tenantId,
                TenantStatus.ACTIVE,
                "secret-ref/acme",
                ProvisioningState.VERIFIED,
                "1",
                OffsetDateTime.now(ZoneOffset.UTC),
                null);
        when(repository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(repository.update(any(TenantRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TenantRecord disabled = service.disable(tenantId);

        assertThat(disabled.status()).isEqualTo(TenantStatus.DISABLED);
        assertThat(disabled.disabledAt()).isNotNull();
        verify(repository).update(disabled);
    }
}
