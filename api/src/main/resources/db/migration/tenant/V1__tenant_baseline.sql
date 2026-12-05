-- Baseline schema for every tenant database.
-- Later tenant migrations are append-only; a new tenant database always
-- receives the complete tenant migration history before activation.

CREATE TABLE tenant_schema_info (
    id INT PRIMARY KEY,
    schema_name VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT tenant_schema_info_name_chk CHECK (btrim(schema_name) <> '')
);

-- The jOOQ codegen parser cannot simulate current_database(); Flyway executes
-- this statement normally. See docs/reference/jooq-codegen.md.
/* [jooq ignore start] */
INSERT INTO tenant_schema_info (id, schema_name)
VALUES (1, current_database());
/* [jooq ignore stop] */
