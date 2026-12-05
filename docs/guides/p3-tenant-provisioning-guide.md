# P3 — Tenant Database Provisioning

**Status:** In progress  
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

Nothing implemented yet — this section is updated as work progresses.

- [x] Branch `feat/p3-tenant-provisioning` created from post-P2 `master`.
- [x] This P3 guide created as the progress/handoff tracker.
- [ ] P3-001 tenant migration baseline implemented and tested.
- [ ] P3-002 provisioning workflow implemented and tested.
- [ ] P3 docs finalized and roadmap updated.

## Implementation status

**Current status:** In progress  
**Last reviewed:** 2026-12-05

### Implementation log

- **2026-12-05 — working tree**: Read architecture decisions, roadmap P3 section,
  P2 guide, and existing P2 code (registry migration, domain, service, jOOQ
  repository, integration test patterns). Created branch
  `feat/p3-tenant-provisioning` from `master` and this guide.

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
**Status:** Not started

Create the tenant migration location and a baseline migration so a fresh tenant
database reaches the current schema using Flyway.

Planned shape (exact details during implementation):

- Tenant migrations live in `api/src/main/resources/db/migration/tenant/`
  (separate from the control-plane `db/migration/control/`).
- `V1__tenant_baseline.sql` creates the first tenant-owned schema objects, e.g.
  an auditable baseline table proving the tenant schema identity. The minimal
  content must be justified; it must not invent business tables that belong to
  later phases.
- A Testcontainers test proves: fresh database + tenant location = current schema.

### P3-002 — Implement tenant provisioning workflow

**Priority:** Critical  
**Depends on:** P2-002 and P3-001  
**Status:** Not started

Implement the application service that walks a registered tenant through
database creation, migration, verification, and activation.

Rules that must hold:

- Provisioning advances the registry's `provisioning_state` step by step
  (`PENDING` → `DATABASE_CREATED` → `MIGRATED` → `VERIFIED`); status becomes
  `ACTIVE` only after `VERIFIED`.
- Tenant database names are derived server-side from the registry's
  `database_reference`; no client-supplied database names/URLs are ever used.
- Database credentials for tenant connections come from configuration, never
  from client input, and are never logged.
- Failed provisioning marks the tenant `PROVISIONING_FAILED`/`FAILED` and never
  activates it.
- Migration state (`migration_version`) is recorded in the control plane after
  migrating.
- The workflow must be idempotent-friendly on retry and must be covered by a
  real PostgreSQL integration test (Testcontainers; H2 is not acceptable).

## How we know P3 is complete

- [ ] A fresh tenant database reaches the current schema using Flyway.
- [ ] New tenants receive the complete current migration history.
- [ ] Failed provisioning leaves the tenant inactive and diagnosable.
- [ ] Migration state is recorded in the control plane.
- [ ] A tenant becomes active only after database creation, migration, and
      verification succeed (proven by an integration test).
- [ ] The P3 acceptance criteria in `docs/plans/implementation-roadmap.md` are
      checked off.
- [ ] All tests pass; no secrets, credentials, or build output committed.

## What happens after P3?

P4 (jOOQ persistence foundation) and then P5 (routing requests to the correct
tenant database). P3 delivers the "house is built and inspected" step; P5
delivers "address of the correct door for each request".
