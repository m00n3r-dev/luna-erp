CREATE TABLE tenant_registry (
    tenant_id UUID PRIMARY KEY,
    status VARCHAR(32) NOT NULL,
    database_reference VARCHAR(255) NOT NULL,
    provisioning_state VARCHAR(32) NOT NULL,
    migration_version VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    disabled_at TIMESTAMPTZ,
    CONSTRAINT tenant_registry_status_chk
        CHECK (status IN ('PROVISIONING', 'PROVISIONING_FAILED', 'READY_TO_VERIFY', 'ACTIVE', 'DISABLED')),
    CONSTRAINT tenant_registry_provisioning_state_chk
        CHECK (provisioning_state IN ('PENDING', 'DATABASE_CREATED', 'MIGRATED', 'VERIFIED', 'FAILED')),
    CONSTRAINT tenant_registry_database_reference_chk
        CHECK (btrim(database_reference) <> ''),
    CONSTRAINT tenant_registry_disabled_at_chk
        CHECK ((status = 'DISABLED' AND disabled_at IS NOT NULL)
            OR (status <> 'DISABLED' AND disabled_at IS NULL)),
    CONSTRAINT tenant_registry_active_state_chk
        CHECK (status <> 'ACTIVE' OR provisioning_state = 'VERIFIED')
);

CREATE INDEX tenant_registry_status_idx ON tenant_registry (status);
CREATE INDEX tenant_registry_provisioning_state_idx ON tenant_registry (provisioning_state);
CREATE UNIQUE INDEX tenant_registry_database_reference_uq ON tenant_registry (database_reference);
