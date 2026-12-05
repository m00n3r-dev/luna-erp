# P5 — Tenant Resolution and Routing

**Status:** In progress
**Last updated:** 2026-12-05
**Depends on:** P2 tenant registry, P3 provisioning, P4 persistence foundation
(architecture decisions §7 "Request routing").

## What is P5?

P3 built each customer's database; P4 made the code that talks to databases
type-safe and correctly layered. But every query still goes to one fixed
database. P5 is the switchboard:

1. **P5-001 — trusted tenant resolver.** A request's tenant is determined only
   from trusted inputs (a validated identity claim, or a server-controlled
   host mapping). A client can never name a database or connection URL.
2. **P5-002 — database-per-tenant routing.** A jOOQ `ConnectionProvider` that
   opens a connection to the *resolved tenant's* database per request, looked
   up in the control plane and only for usable (ACTIVE + VERIFIED) tenants.
   Missing, unknown, disabled, or failed tenants are rejected.
3. **P5-003 — context cleanup.** The resolved tenant lives in a scoped
   context that guaranteed request cleanup (and async/job boundaries) clears,
   so no request or job ever inherits another's tenant.

Phase exit criteria (roadmap): missing/unknown/disabled/unauthorized tenants
rejected; two tenants cannot observe each other's data; tenant context cleared
on success and failure paths.

### Sequencing note (P5-001 vs P6-001)

The roadmap lists P6-001 (JWT resource server) as a dependency of P5-001.
P5-001's scope explicitly allows resolution from "validated identity claims
**or** server-controlled host mapping". P5 implements the **host-mapping**
path first; the resolver interface is designed so P6 adds claim-based
resolution as an additional `TenantResolutionStrategy` without changing
routing (P5-002) at all.

## How to resume this work (for any agent, including a fresh session)

1. Read `AGENTS.md`, `docs/architecture/architecture-decisions.md` (especially
   §2 invariants, §5, §7, §12, §13), and
   `docs/plans/implementation-roadmap.md` (P5 section) first.
2. Work happens on branch `feat/p5-tenant-routing`, **stacked on
   `feat/p4-jooq-persistence`** (which is stacked on P3). Merge order must be
   P3 → P4 → P5. Do not rebase onto bare `master`.
3. **Update this guide every working session**: check off completed checklist
   items, append an Implementation log entry with date/commit/commands/tests,
   and keep "Current work state" accurate. This guide is the handoff document.
4. Keep commits small and meaningful; run tests before claiming anything works.
   **A skipped integration test is not a pass.**

### Environment facts you will need

- Machine: Fedora, rootless Podman 5.8.9, no Docker. Compose provider is
  `podman-compose`.
- Testcontainers endpoint: `systemctl --user start podman.socket`, then run
  Gradle with `DOCKER_HOST=unix:///run/user/1000/podman/podman.sock`.
- Gradle: `api/` is the Gradle root (root project `app`). Run from `api/`:
  `./gradlew -Dorg.gradle.java.installations.paths=/usr/lib/jvm/java-25-openjdk
  --no-configuration-cache clean test`. Never `:api:test`.
- jOOQ codegen is offline DDLDatabase over `db/migration/**/*.sql`;
  `defaultNameCase = "lower"` is load-bearing (see
  `docs/reference/jooq-codegen.md`).
- ArchUnit rules from P4 live in
  `platform.architecture.TransactionAndLayeringArchitectureTest`; new P5 code
  must keep `@Transactional` on services only and keep web/DTO code away from
  persistence/jOOQ.

### Current work state

- [x] Branch `feat/p5-tenant-routing` created from `feat/p4-jooq-persistence`
      (P5 is stacked on P4 → P3).
- [x] This P5 guide created as the progress/handoff tracker.
- [x] P5-001 trusted tenant resolver implemented and security-tested
      (commit `342c196`).
- [x] P5-002 routing connection provider and tenant context implemented
      (commits `51a7822`, `0a3c8c6`).
- [x] P5-002 two-tenant isolation PostgreSQL test passing (4 tests, 0 skipped).
- [x] P5-003 context cleanup and concurrency tests passing (commit `513c4d7`,
      5 tests, 0 skipped).
- [x] Roadmap P5 criteria checked; docs updated.
- [x] Full clean suite green: 59 tests, 0 skipped, 0 failures, 0 errors
      (all PostgreSQL integration tests ran via Podman Testcontainers).

## Implementation status

**Current status:** Complete (not merged; branch stacked on P4 → P3)
**Last reviewed:** 2026-12-05

### Implementation log

- **2026-12-05 — working tree**: Read architecture decisions (§2, §5, §7, §12,
  §13), roadmap P5 section, P3/P4 guides, and existing code
  (`TenantRegistryService.requireUsable`, `TenantDatabaseManager`,
  `JooqConfiguration`, rollback test patterns). Created branch
  `feat/p5-tenant-routing` from `feat/p4-jooq-persistence` and this guide.
  Design decision: implement host-mapping resolution now (P6-001 not started);
  resolver exposes a strategy seam for claim-based resolution in P6.
- **2026-12-05 — commit `342c196`** `feat(p5): trusted tenant resolver with
  server-controlled host mapping`: `TenantContext` (ThreadLocal holder),
  `TenantResolutionStrategy`, `ConfiguredHostTenantResolutionStrategy` (exact
  match, then longest-suffix match; case/trailing-dot normalized; live-map
  lookups so tests can add mappings after wiring), `TenantResolver`
  (strategies → `requireUsable` → bind), `TenantResolutionException`,
  `TenantDatabaseNames`. `TenantResolverSecurityTest`: 10 tests, 0 skipped,
  0 failures — including database-name-shaped hosts never selecting a tenant.
- **2026-12-05 — commit `51a7822`** `feat(p5): wire tenant routing into the
  jOOQ execution path`: `TenantRoutingConfiguration` (host-mappings
  configuration bean, request-host supplier via `RequestContextHolder`,
  routing `ConnectionProvider` from `luna.tenant.database.*`, `@Primary`
  routed `DSLContext`), control context renamed to named bean
  `controlDslContext` with `@Qualifier` in `JooqTenantRegistryRepository` so
  the registry can never be shadowed onto a routed context.
- **2026-12-05 — commit `0a3c8c6`** `test(p5): prove queries route to the
  selected tenant and never cross databases`:
  `TenantRoutingPostgresIntegrationTest` on real PostgreSQL (Testcontainers
  via Podman): two tenants provisioned, each writes/reads only its own rows
  through the routed context; no-context, unknown-id, and disabled-tenant
  queries rejected before any connection opens. 4 tests, 0 skipped.
- **2026-12-05 — commit `513c4d7`** `feat(p5): clear tenant context at the
  servlet-filter execution boundary`: `TenantContextFilter`
  (`OncePerRequestFilter`, conditional on the registry) resolves inside the
  chain and clears in `finally`; `TenantContext.runWithReturning` added
  (returning variant, `runWith` delegates). `TenantContextCleanupTest`:
  cleared after success, after handler exception, and when resolution itself
  fails; nesting restores the previous binding; 16 threads × 200 iterations
  show no cross-thread leakage. 5 tests, 0 skipped, 0 failures.
- **2026-12-05 — docs commit**: roadmap P5 tasks and exit criteria checked
  with verification references; this guide updated. Full clean suite after
  all P5 code: **59 tests, 0 skipped, 0 failures, 0 errors** (`clean test`
  with `DOCKER_HOST=unix:///run/user/1000/podman/podman.sock`; all 6
  PostgreSQL integration test classes ran).

### Known limitations

- This branch is stacked on unmerged P4 (itself on P3); merge order P3 → P4 →
  P5.
- No HTTP layer exists yet; the resolver is exercised as a Java API plus an
  HTTP-header-driven host-mapping strategy ready for the web layer in later
  phases.
- Claim-based tenant resolution and tenant-membership validation wait for P6
  (`architecture-decisions.md` §8: membership is validated independently of
  token parsing).

## P5 tasks

### P5-001 — Implement trusted tenant resolver

**Priority:** Critical
**Depends on:** P2-002 and P6-001 (P6-001 deferred; host-mapping path first —
see sequencing note above)
**Status:** Done (2026-12-05)

Plan:

- `TenantContext` — ThreadLocal-scoped holder for the resolved tenant ID; the
  only sanctioned way tenant state crosses into persistence code.
- `TenantResolutionStrategy` — pluggable resolution; implementations return the
  trusted tenant identifier or decline.
- `ConfiguredHostTenantResolutionStrategy` — server-controlled mapping from
  request host (header-provided once a web layer exists) to tenant ID,
  configured via `luna.tenant.resolution.host-mappings` (exact match, then
  optional suffix match); configuration values only, never client input.
- `TenantResolver` — service that runs strategies, then validates the
  candidate with `TenantRegistryService.requireUsable` (rejecting missing,
  unknown, disabled, and failed-provisioning tenants) and binds `TenantContext`.
- Security tests: client-supplied database names/URLs are never accepted;
  unknown host → reject; disabled/failed tenant → reject; unresolvable →
  reject.

### P5-002 — Implement database-per-tenant routing

**Priority:** Critical
**Depends on:** P3-002, P4-001, and P5-001
**Status:** Done (2026-12-05)

Plan:

- `TenantRoutingConnectionProvider` (jOOQ `ConnectionProvider`) — resolves the
  current tenant from `TenantContext`, looks up the usable tenant record and
  derives the physical database name server-side via
  `TenantDatabaseManager.deriveDatabaseName`, opens a JDBC connection to that
  database only; no tenant context → reject; unusable tenant → reject.
- Connection lifecycle: connections obtained per operation, closed by jOOQ
  after the query; credentials from existing `luna.tenant.database.*`
  configuration, never logged.
- Two-tenant isolation test: two provisioned tenants on one PostgreSQL server;
  a query routed under tenant A's context cannot see tenant B's rows.

### P5-003 — Clear tenant context across execution boundaries

**Priority:** Critical
**Depends on:** P5-002
**Status:** Done (2026-12-05)

Plan:

- Guaranteed cleanup helper around request/job execution
  (`TenantContext.runWith/clear` semantics) plus a servlet-filter-style
  boundary component ready for the web layer.
- Tests: context is cleared after success and after exception; parallel
  execution shows no cross-thread leakage.

## How we know P5 is complete

Roadmap exit criteria (authoritative in `docs/plans/implementation-roadmap.md`):

- [x] Missing, unknown, disabled, and unauthorized tenants are rejected.
      (`TenantResolverSecurityTest`, `TenantRoutingPostgresIntegrationTest`.)
- [x] Two tenants cannot observe each other’s data.
      (`TenantRoutingPostgresIntegrationTest` on real PostgreSQL.)
- [x] Tenant context is cleared on success and failure paths.
      (`TenantContextCleanupTest`.)

Full clean suite as of 2026-12-05: 59 tests, 0 skipped, 0 failures, 0 errors.

## What happens after P5?

P6 (authentication) adds validated JWT identity claims and tenant-membership
checks; the resolver gains a claim-based strategy and the web layer enforces
the boundaries P5 prepared.
