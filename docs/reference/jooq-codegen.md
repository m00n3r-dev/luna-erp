# jOOQ Code Generation Reference

**Purpose:** How Luna ERP turns Flyway migrations into type-safe jOOQ classes,
and the rules for keeping that generation reproducible.
**Status:** Current (P4)
**Last updated:** 2026-12-05

Generated jOOQ sources are build output: they are never committed and are
always regenerated from the migrations.

## How it works

`api/build.gradle.kts` registers a `jooqCodegen` task (plugin
`org.jooq.jooq-codegen-gradle`, jOOQ 3.21.9) configured with a
`DDLDatabase`. The DDLDatabase **parses the migration SQL files offline** —
it never connects to PostgreSQL during a build. The parsed schema becomes
Java classes under `build/generated-src/jooq/main`, package
`com.luna_erp.app.platform.persistence.generated`, and that directory is
added to the main source set; `compileJava` depends on `jooqCodegen`, so a
build always regenerates before compiling.

The generator input is the same SQL Flyway applies:

```text
api/src/main/resources/db/migration/control/*.sql   → control-plane tables
api/src/main/resources/db/migration/tenant/*.sql    → tenant-database tables
```

## The `jooq` configuration block, property by property

| Property | Value | Why |
|---|---|---|
| `database.name` | `org.jooq.meta.extensions.ddl.DDLDatabase` | Parses migration SQL instead of connecting to a live database. |
| `scripts` | `src/main/resources/db/migration/**/*.sql` | One ant-style glob covering both migration folders. See gotcha 1. |
| `sort` | `semantic` | Orders `V1`, `V2`, … `V10` numerically instead of alphabetically, matching Flyway. |
| `defaultNameCase` | `lower` | See gotcha 2. Load-bearing. |
| `generate.pojos` / `generate.daos` | `false` | P4 keeps only tables/records; conventions live in hand-written code. |
| `target.packageName` | `com.luna_erp.app.platform.persistence.generated` | Keeps generated code inside the `platform.persistence` boundary (architecture §13). |
| `target.directory` | `build/generated-src/jooq/main` | Build output; never committed. |

## Gotchas (each has already caused a real failure)

1. **The `scripts` value is ONE ant-style glob; commas are not split.**
   `FilePattern` in jOOQ-meta-extensions treats the whole value as a single
   pattern (`*` within a path segment, `**` across segments). A
   comma-separated list such as `control/*.sql,tenant/*.sql` matches zero
   files, and the generator **silently produces an empty schema** — the
   build still "succeeds". If generated output is empty, check the glob
   first (commit `dc5e37f`).
2. **`defaultNameCase` must stay `lower`.** The default (`as_is`) skips the
   case-transforming listener and lets the internal H2 parser fold
   identifiers to UPPERCASE, generating quoted uppercase SQL
   (`"TENANT_REGISTRY"`) that PostgreSQL can never match (Flyway creates
   lowercase tables). Found in P2, surfaced by the first live registry
   write in P3 (commit `e23c158` on `feat/p3-tenant-provisioning`).
3. **PostgreSQL-only SQL must be wrapped in parser ignore tokens.**
   The codegen parser translates DDL to an internal H2 database; functions
   it cannot simulate fail the whole generation. Wrap such statements in
   `/* [jooq ignore start] */ … /* [jooq ignore stop] */`. Flyway ignores
   these comment tokens and executes the statement normally. Example:
   the `current_database()` INSERT in
   `db/migration/tenant/V1__tenant_baseline.sql` (commit `dc5e37f`).

## The workflow for a schema change

1. Add an **append-only** Flyway migration
   (`db/migration/control/` or `db/migration/tenant/`, never edit an
   applied file — architecture §6).
2. Run `./gradlew jooqCodegen` (from `api/`; see the Gradle notes in the
   phase guides) and confirm the new table appears under
   `build/generated-src/jooq/main`.
3. Write the repository against the generated type-safe API.
4. If the migration uses PostgreSQL-specific SQL, wrap those statements in
   the ignore tokens (gotcha 3) so generation keeps working.
5. Tests: persistence behavior is verified against real PostgreSQL with
   Testcontainers (architecture §12); H2 is not acceptable.

## Related

- Architecture decisions §5 (persistence), §6 (migrations), §12 (tests),
  §13 (package boundaries) — `docs/architecture/architecture-decisions.md`.
- Phase guides: `docs/guides/p3-tenant-provisioning-guide.md`,
  `docs/guides/p4-jooq-persistence-guide.md`.
- P3 gotcha history: `defaultNameCase` fix (commit `e23c158`).
