package com.luna_erp.app.platform.tenant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantDatabaseManagerNameDerivationTest {

    private final TenantDatabaseManager manager = new TenantDatabaseManager(
            null,
            "jdbc:postgresql://localhost:5432/%s",
            "luna",
            "integration-only-password",
            "classpath:db/migration/tenant");

    @Test
    void reducesReferenceToSafeName() {
        assertThat(manager.deriveDatabaseName("secret-ref/acme"))
                .isEqualTo("luna_tenant_secret_ref_acme");
    }

    @Test
    void upperCaseAndPunctuationCollapseToUnderscores() {
        assertThat(manager.deriveDatabaseName("  ACME Corp & Co.  "))
                .isEqualTo("luna_tenant_acme_corp_co");
    }

    @Test
    void truncatesToPostgresIdentifierLimit() {
        String longReference = "t".repeat(200);
        String name = manager.deriveDatabaseName(longReference);
        assertThat(name.length()).isLessThanOrEqualTo(63 + "luna_tenant_".length());
        assertThat(name).startsWith("luna_tenant_");
    }

    @Test
    void rejectsBlankReference() {
        assertThatThrownBy(() -> manager.deriveDatabaseName("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("databaseReference is required");
    }
}
