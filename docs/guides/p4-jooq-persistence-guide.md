# P4 — jOOQ Persistence Foundation

**Status:** In progress
**Last updated:** 2026-12-05
**Depends on:** P2 control-plane tenant registry (merged to `master`) and P3 tenant
migration baseline (P4-001 depends on P3-001).

## What is P4?

P1 made the app configurable, P2 gave it a registry of customers, P3 gave it the
ability to build each customer's database. None of that stores *business data* yet
(invoices, customers, ledger entries).

P4 builds the **rules of the road** every future business module will drive on:

1. **P4-001 — reproducible jOOQ code generation.** Every table in our Flyway
   migrations automatically becomes a type-safe Java class. A typo in a table or
   column name fails the *build*, not a customer request at runtime.
2. **P4-002 — transaction and layering conventions, enforced by the build.**
   Application services own transaction boundaries; repositories are simple
   read/write components; web/DTO code can never reach persistence code directly.
   ArchUnit tests read the source and fail the build if a rule is broken, and
   PostgreSQL integration tests prove transactions roll back on failure.

P4 explicitly does **not** include business modules, tenant routing (P5),
authentication (P6), or audit events (P7).

## How to resume this work (for any agent, including a fresh session)

1. Read `AGENTS.md`, `docs/architecture/architecture-decisions.md` (especially
   §5 Persistence, §6 Migrations, §12 Tests, §13 Package boundaries), and
   `docs/plans/implementation-roadmap.md` (P4 section) first.
2. Work happens on branch `feat/p4-jooq-persistence`, **stacked on
   `feat/p3-tenant-provisioning`** (rebased 2026-12-05, guide commit `a24a7e0`).
   P4-001's codegen input includes the P3 tenant baseline migration, so this
   branch contains all P3 commits; merging P4 to `master` after P3 brings both.
   Do not rebase onto bare `master` — the `tenant/` migration folder and the
   `defaultNameCase = "lower"` codegen fix live only on the P3 branch.
3. **Update this guide every working session**: check off completed checklist
   items, append an Implementation log entry with date/commit/commands/tests,
   and keep "Current work state" accurate. This guide is the handoff document.
4. Keep commits small and meaningful; run tests before claiming anything works.

### Environment facts you will need

- Machine: Fedora, rootless Podman 5.8.9, no Docker. Compose provider is
  `podman-compose` (installed via `sudo dnf install podman-compose`).
- Local control-plane PostgreSQL: `podman compose --env-file infra/postgres/.env
  -f infra/postgres/compose.yaml up -d` (container `luna-erp-local_postgres_1`,
  healthy on localhost:5432). Real `infra/postgres/.env` exists, is git-ignored;
  never display or commit its values.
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
- jOOQ codegen reads migration DDL via DDLDatabase (see `jooq` block in
  `api/build.gradle.kts`). It never connects to a live database during builds.
  **`defaultNameCase = "lower"` is load-bearing** — without it the generator
  emits quoted uppercase identifiers PostgreSQL can never match (see P3 guide,
  commit `e23c158` on `feat/p3-tenant-provisioning`).

### Current work state

- [x] Branch `feat/p4-jooq-persistence` created from `master`, rebased onto
      `feat/p3-tenant-provisioning` (P4 is stacked on P3).
- [x] This P4 guide created as the progress/handoff tracker.
- [x] P4-001 reproducible jOOQ code generation implemented and documented.
- [x] P4-002 transaction conventions, ArchUnit rules, and tests implemented.
- [ ] Roadmap P4 criteria checked; docs updated.

## Implementation status

**Current status:** P4-001 and P4-002 implemented; final verification and docs complete
**Last reviewed:** 2026-12-05

### Implementation log

- **2026-12-05 — commit `a24a7e0`**: Created branch `feat/p4-jooq-persistence`
  from `master` and this guide; rebased onto `feat/p3-tenant-provisioning`
  because P4-001 codegen must read the P3 `tenant/` migration folder and needs
  the `defaultNameCase = "lower"` fix (both P3-only).
- **2026-12-05 — working tree**: Read architecture decisions (§5, §6, §12, §13),
  roadmap P4 section, and existing P2/P3 persistence code
  (`JooqConfiguration`, `JooqTenantRegistryRepository`, `TenantRegistryService`,
  `TenantProvisioningService`).
- **2026-12-05 — commit `dc5e37f` — P4-001 done**: jOOQ codegen now covers both
  migration folders and is documented in
  `docs/reference/jooq-codegen.md` (indexed in `docs/README.md`). Two real
  defects fixed in `api/build.gradle.kts` +
  `db/migration/tenant/V1__tenant_baseline.sql`:
  1. The `scripts` property is ONE ant-style glob; jOOQ's `FilePattern` never
     splits on commas, so the earlier comma-separated wildcard value silently
     parsed zero files and generated an empty schema while the build still
     "succeeded" (debug log showed 0 tables fetched, only H2
     INFORMATION_SCHEMA queries). Fixed with a single glob
     `src/main/resources/db/migration/**/*.sql`.
  2. The tenant baseline's `current_database()` INSERT cannot be simulated by
     the codegen parser's H2 translation and failed generation outright; it is
     now wrapped in `/* [jooq ignore start] */ … /* [jooq ignore stop] */`
     tokens (parser strips them; Flyway executes the statement normally).
     Note: the token text is exactly `[jooq ignore start]`/`[jooq ignore
     stop]` — plain `[ignore]` markers are NOT recognized.
  Verified: `jooqCodegen` generates 9 files including both `tenant_registry`
  and `tenant_schema_info` in lowercase; full clean test via Podman
  Testcontainers: 33 tests, 0 skipped, 0 failures. Both gotchas are
  documented with the workflow in `docs/reference/jooq-codegen.md`.
- **2026-12-05 — commit `75ebf03` — P4-002 (part 1)**: ArchUnit architecture
  tests enforce the transaction and layering conventions
  (`TransactionAndLayeringArchitectureTest`, package
  `platform.architecture`): `@Transactional` only on service classes/methods,
  never on repositories; web/api/dto packages (when they appear) can never
  depend on `..persistence..` or `org.jooq..`; generated jOOQ classes are
  visible only to `platform.persistence..` and `@Repository` classes. Rules
  over not-yet-existing layers use `allowEmptyShould(true)` so they activate
  with the first class in those layers. Added `archunit-junit5:1.5.1`
  (testImplementation).
- **2026-12-05 — commit `f37773a` — P4-002 (part 2)**: rollback-proving PostgreSQL integration
  test `ServiceTransactionRollbackPostgresIntegrationTest` (package
  `platform.persistence`). It boots a real Spring context with production
  wiring — `DataSourceTransactionManager`, `TransactionAwareDataSourceProxy`
  behind the jOOQ `DSLContext` (same as `JooqConfiguration`),
  `@EnableTransactionManagement` proxying the real `TenantRegistryService` and
  `JooqTenantRegistryRepository` — against Testcontainers PostgreSQL and
  proves: a successful service transaction commits durably (verified from an
  independent transaction-free session), and a failure inside a service
  transaction rolls back the repository write made before it (a test-local
  `ExplodingRegisterService` provides the deliberate post-write failure, since
  no production service has one). Test classes are excluded from the ArchUnit
  analysis. Verified: focused run 2 tests, 0 skipped, 0 failures; full clean
  test via Podman Testcontainers: 40 tests (was 33), 0 skipped, 0 failures.

### Known limitations

- This branch is stacked on unmerged P3 (`feat/p3-tenant-provisioning`); see
  "How to resume" item 2. Merge order must be P3 then P4.
- P4 delivers conventions and a reference slice, not business tables. Business
  modules start in later phases and must follow these conventions.

## P4 tasks

### P4-001 — Configure jOOQ code generation

**Priority:** High
**Depends on:** P3-001
**Status:** Done (2026-12-05, commit `dc5e37f`)

Implemented:

- `jooqCodegen` (Gradle plugin `org.jooq.jooq-codegen-gradle`, DDLDatabase)
  parses `db/migration/**/*.sql` (control + tenant folders) offline — never a
  live database. Output: `build/generated-src/jooq/main`, package
  `com.luna_erp.app.platform.persistence.generated`; wired into `compileJava`
  so every build regenerates.
- `sort = semantic` orders versions like Flyway; `defaultNameCase = "lower"`
  keeps identifiers PostgreSQL-compatible (see P3 guide).
- PostgreSQL-only SQL (e.g. `current_database()`) is wrapped in
  `[jooq ignore start]`/`[jooq ignore stop]` comment tokens that the parser
  strips and Flyway ignores.
- The workflow (add migration → regenerate → type-safe API) and all gotchas
  are documented in `docs/reference/jooq-codegen.md` (indexed in
  `docs/README.md`).
- Verified: generation repeatable via `clean` + `jooqCodegen` (empty
  `build/`), both tables generated lowercase, full clean test 33 tests,
  0 skipped, 0 failures via Podman Testcontainers.

### P4-002 — Establish transaction conventions

**Priority:** High
**Depends on:** P4-001
**Status:** Done (2026-12-05, commits `75ebf03` and `f37773a`)

Implemented:

- ArchUnit rules (`TransactionAndLayeringArchitectureTest`,
  `archunit-junit5:1.5.1`) enforce, at build time:
  - `@Transactional` appears only on application-service classes/methods and
    never on `@Repository` classes — services own transaction boundaries.
  - Web/api/dto packages (when they first appear) can never depend on
    `..persistence..` or `org.jooq..` — controllers and DTOs call services,
    never persistence.
  - Generated jOOQ classes are visible only to `platform.persistence..` and
    `@Repository` classes — services and API models see domain records only.
  - Rules over not-yet-existing layers allow an empty check so they activate
    the moment those layers appear; tests are excluded from analysis.
- `ServiceTransactionRollbackPostgresIntegrationTest` proves the transaction
  behavior on real PostgreSQL through production wiring
  (`DataSourceTransactionManager` + `TransactionAwareDataSourceProxy` behind
  the jOOQ `DSLContext`, `@EnableTransactionManagement`): a successful service
  transaction commits (read back from an independent session), and a failure
  inside a service transaction rolls back the repository write made before it.
- Verified: full clean test via Podman Testcontainers — 40 tests, 0 skipped,
  0 failures.

## How we know P4 is complete

Roadmap exit criteria (authoritative in `docs/plans/implementation-roadmap.md`):

- [x] jOOQ generation is documented and reproducible.
- [x] Transactions are owned by application services.
- [x] Persistence code is isolated from API DTOs.

## What happens after P4?

P5 (tenant resolution and routing) picks the correct tenant database for each
request — P4 makes the code that will run against those databases type-safe and
correctly layered.
