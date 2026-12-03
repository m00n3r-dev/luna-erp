package com.luna_erp.app.platform.tenant;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TenantRegistryMigrationTest {

    @Test
    void definesTheControlPlaneTenantRegistryMigration() throws Exception {
        Path migration = Path.of("src/main/resources/db/migration/control/V1__create_tenant_registry.sql");
        String sql = Files.readString(migration);

        assertThat(sql)
                .contains("CREATE TABLE tenant_registry")
                .contains("tenant_id UUID PRIMARY KEY")
                .contains("database_reference VARCHAR(255) NOT NULL")
                .contains("tenant_registry_status_chk")
                .contains("tenant_registry_provisioning_state_chk")
                .contains("tenant_registry_active_state_chk")
                .contains("CREATE UNIQUE INDEX tenant_registry_database_reference_uq");
    }
}
