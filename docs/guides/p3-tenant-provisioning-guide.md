# P3 — Tenant Database Provisioning

**Status:** Tasks complete; docs finalized  
**Last updated:** 2026-12-05  
**Depends on:** P2 control-plane tenant registry (merged to `master`)

## What is P3?

P2 created the control-plane registry: it knows who customers are and what their
database should be called. It cannot create those databases yet.

P3 is the workflow that actually creates each customer's own PostgreSQL database,
prepares it with the complete tenant migration history, verifies it, and only then
allows the tenant to become active.

Per-tenant workflow (architecture decision §7 "Provisioning workflow"):

```text
1. Register the tenant in the control plane   (exists since P2)
2. Create or allocate the tenant database     (P3)
3. Apply the complete Flyway tenant history   (P3)
4. Run schema and health verification         (P3)
5. Mark the tenant active only after success  (P3)
```

Failure at any step leaves the tenant non-active and diagnosable
(`PROVISIONING_FAILED` / `FAILED`). Traffic is never routed to a half-provisioned
database (routing itself is P5).

## How to resume this work (for any agent, including a fresh session)

1. Read `AGENTS.md`, `docs/architecture/architecture-decisions.md`, and
   `docs/plans/implementation-roadmap.md` (P3 section) first.
2. Work happens on branch `feat/p3-tenant-provisioning`, based on `master` after
   the P2 merge.
3. **Update this guide every working session**: check off completed checklist
   items, append an Implementation log entry with date/commit/commands/tests,
   and keep "Current work state" accurate. This guide is the handoff document.
4. Keep commits small and meaningful; run tests before claiming anything works.

### Environment facts you will need

- Machine: Fedora, rootless Podman 5.8.9, no Docker. Compose provider is
  `podman-compose` (installed via `sudo dnf install podman-compose`).
- Local control-plane PostgreSQL: `podman compose --env-file infra/postgres/.env
  -f infra/postgres/compose.yaml up -d` (container `luna-erp-local_postgres_1`,
  healthy on localhost:5432). Real `infra/postgres/.env` exists, is git-ignored.
- Testcontainers endpoint: `systemctl --user start podman.socket`, then run
  Gradle with `DOCKER_HOST=unix:///run/user/1000/podman/podman.sock`.
- Gradle: `api/` is the Gradle root (root project `app`). Run from `api/`:
  `./gradlew -Dorg.gradle.java.installations.paths=/usr/lib/jvm/java-25-openjdk clean test`
  (add `--no-configuration-cache` if the config cache misbehaves).
  Never `:api:test` — there is no `api` subproject.
- App start (local): from repo root `set -a; source infra/postgres/.env; set +a`,
  then from `api/` run `bootRun`. Spring Boot 4 needs
  `org.springframework.boot:spring-boot-flyway` for Flyway auto-configuration
  (already in `build.gradle.kts`; missing it = silent no-migration startup).
- jOOQ codegen reads `src/main/resources/db/migration/control/V1__*.sql` via
  DDLDatabase (see `jooq` block in `api/build.gradle.kts`).

### Current work state

- [x] Branch `feat/p3-tenant-provisioning` created from post-P2 `master`.
- [x] This P3 guide created as the progress/handoff tracker.
- [x] P3-001 tenant migration baseline implemented and tested (commit `cab1c18`).
- [x] P3-002 provisioning workflow implemented and tested (commits `e23c158`,
      `5e6b1d2`, `4dbb3d6`).
- [x] P3 docs finalized and roadmap updated (commit `622a671`).

## Implementation status

**Current status:** In progress  
**Last reviewed:** 2026-12-05

### Implementation log

- **2026-12-05 — working tree**: Read architecture decisions, roadmap P3 section,
  P2 guide, and existing P2 code (registry migration, domain, service, jOOQ
  repository, integration test patterns). Created branch
  `feat/p3-tenant-provisioning` from `master` and this guide.
- **2026-12-05 — commit `cab1c18` — P3-001 done**: Added
  `api/src/main/resources/db/migration/tenant/V1__tenant_baseline.sql` (creates
  `tenant_schema_info` recording `current_database()`) and
  `TenantSchemaMigrationPostgresIntegrationTest` (Testcontainers
  `postgres:17.6`, tenant location `classpath:db/migration/tenant`). Verified:
  `systemctl --user start podman.socket`; from `api/`
  `DOCKER_HOST=unix:///run/user/1000/podman/podman.sock ./gradlew
  -Dorg.gradle.java.installations.paths=/usr/lib/jvm/java-25-openjdk
  --no-configuration-cache clean test` — 18 tests, 0 skipped, 0 failures.
  Gotcha found: JUnit runs test methods alphabetically against the shared
  static `@Container`, so a "no-op re-run" method can pre-migrate the database
  before a "fresh database" method — keep fresh-migrate and re-run assertions
  in one test method, ordered by design.
- **2026-12-05 — commits `e23c158`, `5e6b1d2`, `4dbb3d6` — P3-002 done**:
  Provisioning workflow implemented and verified end to end.
  - `e23c158` fix: jOOQ DDLDatabase codegen upper-cased identifiers by default,
    generating quoted uppercase SQL (`"TENANT_REGISTRY"`) that PostgreSQL never
    matches (Flyway creates lowercase tables). Fixed in `api/build.gradle.kts`
    with `defaultNameCase = "lower"` in the `jooq` block. Latent P2 defect —
    surfaced by the first live registry write in the P3 integration test.
    (Debugging note: `defaultNameCase`'s default is already `as_is`, which
    skips the case-transforming listener and lets the internal H2 parser fold
    names to uppercase; `lower` emits quoted lowercase names that match.)
  - `5e6b1d2` feat: `TenantProvisioningService` (state-gated steps: create →
    migrate → verify → activate; failure marks `PROVISIONING_FAILED`/`FAILED`
    and never activates; retry resumes from recorded state) and
    `TenantDatabaseManager` (server-side name derivation
    `luna_tenant_<normalized>` with strict `[a-z][a-z0-9_]{0,62}` validation
    before any SQL, idempotent `CREATE DATABASE`, Flyway tenant migration
    returning `targetSchemaVersion`, schema verification query). Configuration:
    `luna.tenant.database.url-template`, `.username`, `.password`,
    `.migrations-location` (env-derived defaults; credentials never logged).
  - `4dbb3d6` test: 8 unit tests (workflow walk, resume, failure paths,
    VERIFIED-only activation, derivation) + 4 name-derivation tests +
    `TenantProvisioningPostgresIntegrationTest` (Testcontainers
    `postgres:17.6`, `@TestMethodOrder(OrderAnnotation)` over one shared
    server: end-to-end provision+activate, no-op re-provision, forced
    migration failure leaving tenant inactive).
  Verified: same Podman Testcontainers command as P3-001 — focused
  integration test 3/3 green, then full `clean test`: **33 tests, 0 skipped,
  0 failures**.
  Gotchas found this round:
  - Testcontainers 2.0.5 `PostgreSQLContainer` is not a `DataSource`; wrap
    `getJdbcUrl()` in Spring's `DriverManagerDataSource` (`SimpleDriverDataSource`
    fails with "Driver has not been set" unless a driver instance is given).
  - `DSL.using(url, user, password)` has no dialect parameter and renders with
    a default dialect; always pass `SQLDialect.POSTGRES` (e.g.
    `DSL.using(dataSource, SQLDialect.POSTGRES)`) when building a `DSLContext`
    by hand in tests.

### Known limitations

- P3 does not route business requests to tenant databases (P5) and does not
  authenticate callers (P6). Provisioning is an application-service capability,
  not yet an HTTP API.
- Audit events for lifecycle changes wait for the audit phase (P7); the P2 guide
  documents this dependency.

## P3 tasks

### P3-001 — Create tenant schema migration baseline

**Priority:** Critical  
**Depends on:** P0-001  
**Status:** Done (2026-12-05, commit `cab1c18`)

Implemented:

- Tenant migrations live in `api/src/main/resources/db/migration/tenant/`
  (separate from the control-plane `db/migration/control/`).
- `V1__tenant_baseline.sql` creates `tenant_schema_info` (one row recording
  `current_database()`), a minimal tenant-owned table proving the tenant schema
  identity without inventing business tables from later phases.
- `TenantSchemaMigrationPostgresIntegrationTest` (Testcontainers
  `postgres:17.6`) proves: fresh database + tenant location reaches version 1;
  re-running is a no-op; the recorded schema name matches the tenant database
  name.

### P3-002 — Implement tenant provisioning workflow

**Priority:** Critical  
**Depends on:** P2-002 and P3-001  
**Status:** Done (2026-12-05, commits `e23c158`, `5e6b1d2`, `4dbb3d6`)

Implemented:

- `TenantProvisioningService` walks a registered tenant through the workflow,
  gating each step on the current `provisioning_state`: `PENDING` → create
  database → `DATABASE_CREATED` → migrate → `MIGRATED` (+ `migration_version`
  recorded) → verify → `VERIFIED` → status `ACTIVE`. Failure marks
  `PROVISIONING_FAILED`/`FAILED` before rethrowing, so a retry resumes from the
  recorded state and a failed tenant is never activated.
- `TenantDatabaseManager` derives the physical database name server-side from
  the registry's `database_reference` (`luna_tenant_` + normalized reference,
  truncated to the PostgreSQL 63-character identifier limit), validates it with
  `[a-z][a-z0-9_]{0,62}` before any SQL use, creates databases idempotently
  (checks `pg_database` first), migrates with Flyway using the tenant location
  `classpath:db/migration/tenant`, and verifies by reading the baseline row.
- Tenant connection credentials come from configuration
  (`luna.tenant.database.username` / `.password`, defaulting to the control
  plane's `CONTROL_DATABASE_USERNAME` / `CONTROL_DATABASE_PASSWORD` env vars);
  they are never logged.
- `activate(tenantId)` is a separate transactional operation requiring
  `VERIFIED` (satisfying the registry's ACTIVE⟹VERIFIED CHECK constraint).
- Tests: unit tests for the state machine and name derivation; a real
  PostgreSQL Testcontainers integration test proving end-to-end provisioning,
  no-op re-provisioning, and failure leaving the tenant inactive.

## How we know P3 is complete

- [x] A fresh tenant database reaches the current schema using Flyway.
- [x] New tenants receive the complete current migration history.
- [x] Failed provisioning leaves the tenant inactive and diagnosable.
- [x] Migration state is recorded in the control plane.
- [x] A tenant becomes active only after database creation, migration, and
      verification succeed (proven by an integration test).
- [x] The P3 acceptance criteria in `docs/plans/implementation-roadmap.md` are
      checked off.
- [x] All tests pass; no secrets, credentials, or build output committed.

## What happens after P3?

P4 (jOOQ persistence foundation) and then P5 (routing requests to the correct
tenant database). P3 delivers the "house is built and inspected" step; P5
delivers "address of the correct door for each request".
