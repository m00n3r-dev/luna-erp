-- Baseline schema for every tenant database.
-- Later tenant migrations are append-only; a new tenant database always
-- receives the complete tenant migration history before activation.

CREATE TABLE tenant_schema_info (
    id INT PRIMARY KEY,
    schema_name VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT tenant_schema_info_name_chk CHECK (btrim(schema_name) <> '')
);

INSERT INTO tenant_schema_info (id, schema_name)
VALUES (1, current_database());
