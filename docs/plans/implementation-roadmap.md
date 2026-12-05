# Luna ERP Implementation Roadmap

**Status:** Approved implementation tracker  
**Source of truth:** [`../architecture/architecture-decisions.md`](../architecture/architecture-decisions.md)  
**Last updated:** 2026-12-02

This roadmap converts the approved Luna ERP architecture into executable steps. Agents must work in dependency order, update task status, and satisfy acceptance criteria before marking work complete.

## How to use this roadmap

- Work from top to bottom unless a dependency is explicitly reviewed.
- A task is complete only when its acceptance criteria and verification checks pass.
- Every schema change requires a Flyway migration.
- Every behavior change requires tests.
- Every agent must read `docs/architecture/architecture-decisions.md` before starting.
- Status values: `Not started`, `In progress`, `Blocked`, `Done`.
- Priority values: `Critical`, `High`, `Medium`, `Low`.
- Do not silently change an architecture decision. Document the proposed deviation first.

## Dependency order

```text
P0 Foundation
  -> P1 Configuration
  -> P2 Control plane
  -> P3 Tenant provisioning
  -> P4 jOOQ persistence
  -> P5 Tenant routing
  -> P6 Authentication/authorization
  -> P7 Audit/observability
  -> P8 Accounting foundation
  -> P9 Posting and period controls
  -> P10 First vertical slice
  -> P11 Remaining MVP modules
  -> P12 Hardening and release
```

---

## Phase P0 — Foundation and compatibility

**Objective:** Establish a supported, reproducible Java/Spring Boot/Gradle/PostgreSQL baseline and enforce package boundaries.

### Tasks

- [ ] **P0-001 — Pin and verify platform compatibility**
  - Scope: Java 25, Spring Boot, Gradle, PostgreSQL, Flyway, and jOOQ versions.
  - Depends on: None.
  - Acceptance: Local and CI builds pass on the supported toolchain; versions are documented.
  - Verification: Gradle build and CI smoke build.
  - Priority: High.

- [ ] **P0-002 — Establish package-by-feature conventions**
  - Scope: Create the platform, accounting, sales, inventory, and customer package boundaries.
  - Depends on: P0-001.
  - Acceptance: Architecture tests can enforce boundaries and controllers cannot bypass application services.
  - Verification: ArchUnit boundary test.
  - Priority: High.

### Phase exit criteria

- [ ] Supported toolchain is documented.
- [ ] Clean build passes locally and in CI.
- [ ] Package boundary rules are present and passing.

---

## Phase P1 — Configuration and environments

**Objective:** Create safe local, test, and production configuration profiles without committing secrets.

### Tasks

- [x] **P1-001 — Create configuration profiles**
  - Scope: Local, test, and production profiles; database, security, migration, and observability settings.
  - Depends on: P0-001.
  - Acceptance: No credentials are committed; profile startup is deterministic.
  - Verification: Profile context tests.
  - Priority: High.

- [x] **P1-002 — Configure structured logging and correlation IDs**
  - Scope: Structured logs, request/correlation ID propagation, and sensitive-field redaction.
  - Depends on: P1-001.
  - Acceptance: Correlation IDs appear in logs and sensitive values are absent.
  - Verification: Logging integration test.
  - Priority: High.

### Phase exit criteria

- [x] Profiles start successfully with environment-provided secrets.
- [x] Configuration contains no customer data or credentials.
- [x] Correlation IDs are available to downstream services and audit writers.
- [x] Production fails fast when required security configuration is missing.
- [x] Sensitive-value sanitization is covered by tests.
- [ ] Production log output is verified in the deployment runtime.

---

## Phase P2 — Control-plane tenant registry

**Objective:** Create the control-plane database used to discover and manage customer databases.

### Tasks

- [x] **P2-001 — Create tenant registry migration**
  - Scope: Tenant ID, status, database/secret reference, provisioning state, migration state, and lifecycle timestamps.
  - Depends on: P0-001.
  - Acceptance: Registry schema enforces required fields and valid lifecycle states.
  - Verification: Migration-definition test passes; migration applied live to local PostgreSQL on 2026-12-05 (`flyway_schema_history` version 1 success).
  - Priority: Critical.

- [x] **P2-002 — Implement tenant registry repository and service**
  - Scope: Create, find, disable, and validate tenant records.
  - Depends on: P2-001 and P4-001.
  - Acceptance: Unknown, disabled, and incomplete tenants are rejected.
  - Verification: Repository/service unit tests pass; PostgreSQL Testcontainers integration test passes (2026-12-05, 0 skipped).
  - Priority: Critical.

### Phase exit criteria

- [x] Control-plane migrations run successfully.
- [ ] Tenant lifecycle is explicit and audited.
- [x] Tenant lookup cannot return disabled or incomplete tenants as active.

---

## Phase P3 — Tenant database provisioning

**Objective:** Provision customer databases and apply the complete tenant Flyway history before activation.

### Tasks

- [x] **P3-001 — Create tenant schema migration baseline**
  - Scope: Initial tenant schema migration location and baseline tables.
  - Depends on: P0-001.
  - Acceptance: A fresh tenant database reaches the current schema using Flyway.
  - Verification: Testcontainers migration test.
  - Priority: Critical.
  - Done: 2026-12-05, commit `cab1c18` (guide: `docs/guides/p3-tenant-provisioning-guide.md`).

- [x] **P3-002 — Implement tenant provisioning workflow**
  - Scope: Register, create database, migrate, verify health, and activate.
  - Depends on: P2-002 and P3-001.
  - Acceptance: A tenant becomes active only after database creation, migration, and verification succeed.
  - Verification: Provisioning integration test.
  - Priority: Critical.
  - Done: 2026-12-05, commits `e23c158`, `5e6b1d2`, `4dbb3d6` (Testcontainers provisioning integration test: end-to-end activate, no-op re-provision, failure leaves tenant inactive).

### Phase exit criteria

- [x] New tenants receive the complete current migration history.
- [x] Failed provisioning leaves the tenant inactive and diagnosable.
- [x] Migration state is recorded in the control plane.

---

## Phase P4 — jOOQ persistence foundation

**Objective:** Generate type-safe database access and establish transaction/persistence conventions.

### Tasks

- [x] **P4-001 — Configure jOOQ code generation**
  - Scope: Generate classes from the PostgreSQL schema in a reproducible build step.
  - Depends on: P3-001.
  - Acceptance: Generated classes compile and generation is repeatable.
  - Verification: Generation and build test.
  - Priority: High.
  - Done: 2026-12-05, commit `dc5e37f` (guide: `docs/guides/p4-jooq-persistence-guide.md`; reference: `docs/reference/jooq-codegen.md`). DDLDatabase parses both migration folders offline, wired into `compileJava`.

- [x] **P4-002 — Establish transaction conventions**
  - Scope: Application-service transaction boundaries, repository conventions, and transaction error handling.
  - Depends on: P4-001.
  - Acceptance: Services own transaction boundaries; controllers cannot bypass persistence rules.
  - Verification: ArchUnit and integration tests.
  - Priority: High.
  - Done: 2026-12-05, commits `75ebf03` (ArchUnit rules) and `f37773a` (rollback test; guide: `docs/guides/p4-jooq-persistence-guide.md`). ArchUnit enforces service-owned `@Transactional`, layer isolation, generated-class visibility; PostgreSQL integration test proves commit and rollback through production wiring (2026-12-05, 0 skipped).

### Phase exit criteria

- [x] jOOQ generation is documented and reproducible.
- [x] Transactions are owned by application services.
- [x] Persistence code is isolated from API DTOs.

---

## Phase P5 — Tenant resolution and routing

**Objective:** Resolve trusted tenants and route every business query to the correct customer database.

### Tasks

- [x] **P5-001 — Implement trusted tenant resolver**
  - Scope: Resolve tenant from validated identity claims or server-controlled host mapping.
  - Depends on: P2-002 and P6-001.
  - Acceptance: Client-supplied arbitrary database names or URLs are never accepted.
  - Verification: Resolver security tests.
  - Priority: Critical.
  - Status: Done (2026-12-05). Host-mapping path implemented first (P6-001 not
    started); `TenantResolutionStrategy` is the seam for claim-based resolution
    in P6. Security tests: `TenantResolverSecurityTest` (10 tests) proves
    client-supplied database names are never accepted, database-name-shaped
    hosts never select a tenant, and unknown/disabled/failed tenants are
    rejected before anything binds.

- [x] **P5-002 — Implement database-per-tenant routing**
  - Scope: Routing connection provider, connection lifecycle, and tenant database lookup.
  - Depends on: P3-002, P4-001, and P5-001.
  - Acceptance: Queries route to the selected tenant and never cross databases.
  - Verification: Two-tenant isolation test.
  - Priority: Critical.
  - Status: Done (2026-12-05). `TenantRoutingConnectionProvider` (jOOQ
    `ConnectionProvider`) validates through `TenantRegistryService.requireUsable`
    before opening any connection; the tenant-routed `DSLContext` is `@Primary`
    while the registry stays pinned to the named `controlDslContext`. The
    two-tenant isolation test (`TenantRoutingPostgresIntegrationTest`, real
    PostgreSQL via Testcontainers) proves each tenant sees only its own rows
    and unknown/disabled tenants are rejected before a connection opens.

- [x] **P5-003 — Clear tenant context across execution boundaries**
  - Scope: Request cleanup, async work, scheduled jobs, and message consumers.
  - Depends on: P5-002.
  - Acceptance: No tenant context leaks between requests or jobs.
  - Verification: Concurrency and cleanup tests.
  - Priority: Critical.
  - Status: Done (2026-12-05). `TenantContextFilter` (servlet boundary) clears
    the context in a `finally` block on success and failure paths;
    `TenantContext.runWith`/`runWithReturning` restore the previous binding for
    nested/async boundaries. `TenantContextCleanupTest` proves cleanup after
    success, handler failure, and resolution failure, plus a 16-thread
    parallel test with no cross-thread leakage.

### Phase exit criteria

- [x] Missing, unknown, disabled, and unauthorized tenants are rejected.
  (Verified by `TenantResolverSecurityTest` and `TenantRoutingPostgresIntegrationTest`.)
- [x] Two tenants cannot observe each other’s data.
  (Verified by `TenantRoutingPostgresIntegrationTest` on real PostgreSQL.)
- [x] Tenant context is cleared on success and failure paths.
  (Verified by `TenantContextCleanupTest`.)

---

## Phase P6 — Authentication and authorization

**Objective:** Validate external identity tokens and enforce business permissions at HTTP and service boundaries.

### Tasks

- [ ] **P6-001 — Configure OAuth2 resource-server JWT validation**
  - Scope: Issuer, audience, signature, expiry, and required claims.
  - Depends on: P0-001.
  - Acceptance: Invalid, expired, wrong-audience, and wrong-issuer tokens are rejected.
  - Verification: Security integration tests.
  - Priority: Critical.

- [ ] **P6-002 — Map identity and validate tenant membership**
  - Scope: Internal principal with user ID, tenant ID, and permissions.
  - Depends on: P5-001 and P6-001.
  - Acceptance: Unauthorized tenant membership is rejected before business access.
  - Verification: Security and tenant tests.
  - Priority: Critical.

- [ ] **P6-003 — Add method-level business permissions**
  - Scope: Permissions such as `sales.post`, `inventory.receive`, and `accounting.close_period`.
  - Depends on: P6-002.
  - Acceptance: Permissions are enforced at application services, not only controllers.
  - Verification: Authorization tests.
  - Priority: Critical.

### Phase exit criteria

- [ ] Authentication validates all required token properties.
- [ ] Tenant membership is checked independently of token parsing.
- [ ] Unauthorized service calls fail even if invoked outside HTTP controllers.

---

## Phase P7 — Audit and observability

**Objective:** Add immutable operational audit records, correlation IDs, metrics, and tracing.

### Tasks

- [ ] **P7-001 — Create immutable tenant audit migration**
  - Scope: Actor, action, entity, timestamp, request ID, change set, and redaction metadata.
  - Depends on: P3-001.
  - Acceptance: Audit schema supports required traceability and prevents invalid records.
  - Verification: Migration and constraint tests.
  - Priority: High.

- [ ] **P7-002 — Implement transactional audit writer**
  - Scope: Explicit application audit events and sensitive-field redaction.
  - Depends on: P7-001 and P4-002.
  - Acceptance: Important business actions create audit records atomically.
  - Verification: Audit integration tests.
  - Priority: High.

- [ ] **P7-003 — Add Actuator, metrics, and tracing**
  - Scope: Allowlisted health endpoints, Micrometer metrics, and OpenTelemetry-compatible traces.
  - Depends on: P1-002.
  - Acceptance: Health and metrics are restricted appropriately; traces carry correlation context.
  - Verification: Observability smoke tests.
  - Priority: Medium.

### Phase exit criteria

- [ ] Important business actions have audit records.
- [ ] Audit records identify actor, tenant, entity, time, and request.
- [ ] Health, metrics, and traces do not expose secrets or financial payloads.

---

## Phase P8 — Accounting foundation

**Objective:** Implement chart of accounts, fiscal periods, journal schema, and database-enforced accounting invariants.

### Tasks

- [ ] **P8-001 — Create chart of accounts and fiscal period migrations**
  - Scope: Account hierarchy, account status, period lifecycle, and uniqueness constraints.
  - Depends on: P3-001.
  - Acceptance: Accounts and periods have valid lifecycle and uniqueness constraints.
  - Verification: PostgreSQL schema tests.
  - Priority: Critical.

- [ ] **P8-002 — Create immutable journal migrations**
  - Scope: Journal headers, lines, debit/credit amounts, currency, source references, and posted state.
  - Depends on: P8-001.
  - Acceptance: Database prevents invalid posted state and supports source references.
  - Verification: Constraint tests.
  - Priority: Critical.

- [ ] **P8-003 — Implement money and journal domain invariants**
  - Scope: `BigDecimal`, currency, scale/rounding, debit/credit balancing, and validation.
  - Depends on: P8-002.
  - Acceptance: Invariants are deterministic and independent of controllers.
  - Verification: Unit property/invariant tests.
  - Priority: Critical.

### Phase exit criteria

- [ ] Journals use exact decimal values and explicit currencies.
- [ ] Posted journals are immutable.
- [ ] Database and domain layers both enforce balance and validity rules.

---

## Phase P9 — Posting and period controls

**Objective:** Implement posting, reversal, idempotency, concurrency control, and fiscal-period closing.

### Tasks

- [ ] **P9-001 — Implement journal posting service**
  - Scope: Permission checks, open-period checks, balance checks, and atomic posting.
  - Depends on: P8-003, P6-003, and P7-002.
  - Acceptance: Only authorized users can post balanced journals into open periods.
  - Verification: Posting integration tests.
  - Priority: Critical.

- [ ] **P9-002 — Implement reversal and adjustment workflow**
  - Scope: New linked journals for corrections; original posted records remain unchanged.
  - Depends on: P9-001.
  - Acceptance: Corrections are traceable and balanced.
  - Verification: Reversal integration tests.
  - Priority: Critical.

- [ ] **P9-003 — Implement idempotency and concurrency controls**
  - Scope: Idempotency keys, row locks, transaction isolation, and retry handling.
  - Depends on: P9-001.
  - Acceptance: Retries do not duplicate journals; close/post races are safe.
  - Verification: Concurrency and retry tests.
  - Priority: Critical.

- [ ] **P9-004 — Implement fiscal-period closing**
  - Scope: Close workflow, authorization, locking, and audit event.
  - Depends on: P9-001 and P9-003.
  - Acceptance: Closed periods reject new postings and produce an audit record.
  - Verification: Period-close tests.
  - Priority: Critical.

### Phase exit criteria

- [ ] Posting is atomic and authorized.
- [ ] Reversal is the only correction path for posted journals.
- [ ] Idempotency and concurrency behavior are tested.
- [ ] Closed periods cannot receive new postings.

---

## Phase P10 — First vertical slice

**Objective:** Connect one source document to a balanced, auditable journal in one transaction.

### Tasks

- [ ] **P10-001 — Implement the first source-document vertical slice**
  - Scope: Prefer Sale as the first slice; include API DTOs, application service, domain validation, persistence, audit, and journal posting.
  - Depends on: P9-001 and P9-003.
  - Acceptance: A valid source document creates an auditable balanced journal atomically; retries are idempotent.
  - Verification: End-to-end Testcontainers test.
  - Priority: Critical.

### Phase exit criteria

- [ ] One complete business workflow works end to end.
- [ ] The workflow is tenant-isolated and permission-protected.
- [ ] The source document and journal are traceable in both directions.
- [ ] Failure rolls back the business document, journal, and required audit event together.

---

## Phase P11 — Remaining MVP modules

**Objective:** Implement GRN, returns, transfers, customers, inventory, and their accounting effects.

### Tasks

- [ ] **P11-001 — Implement GRN and inventory receipt accounting**
  - Depends on: P10-001.
  - Acceptance: GRN updates inventory and posts the approved accounting effect.
  - Verification: GRN end-to-end tests.
  - Priority: High.

- [ ] **P11-002 — Implement returns and reversal accounting**
  - Depends on: P10-001.
  - Acceptance: Returns adjust inventory and accounting correctly with source links.
  - Verification: Return end-to-end tests.
  - Priority: High.

- [ ] **P11-003 — Implement stock transfers and inventory controls**
  - Depends on: P10-001.
  - Acceptance: Transfers preserve inventory integrity and audit history.
  - Verification: Transfer isolation and invariant tests.
  - Priority: High.

- [ ] **P11-004 — Implement customer master data**
  - Depends on: P5-002 and P6-003.
  - Acceptance: Customer data is tenant-isolated, validated, authorized, and auditable.
  - Verification: Customer API and security tests.
  - Priority: High.

### Phase exit criteria

- [ ] Sale, GRN, Return, Transfer, and Customer MVP workflows are implemented.
- [ ] Each accounting-producing workflow has balanced journal tests.
- [ ] Inventory and accounting changes are transactionally consistent.

---

## Phase P12 — Hardening and release readiness

**Objective:** Complete security, performance, backup, recovery, and release checks.

### Tasks

- [ ] **P12-001 — Add CI security and architecture gates**
  - Scope: Dependency scanning, static analysis, architecture checks, and test gates.
  - Depends on: P10-001.
  - Acceptance: CI blocks known vulnerabilities and boundary violations.
  - Verification: CI pipeline validation.
  - Priority: High.

- [ ] **P12-002 — Perform tenant-isolation and security review**
  - Scope: Threat model, authorization review, tenant escape review, secrets review, and authorized penetration testing.
  - Depends on: P11-004.
  - Acceptance: Findings are resolved or documented with owners and deadlines.
  - Verification: Security review and authorized penetration test.
  - Priority: Critical.

- [ ] **P12-003 — Verify backup and disaster recovery**
  - Scope: Backup, restore, migration rollback, and representative tenant recovery drill.
  - Depends on: P12-002.
  - Acceptance: Recovery objectives are tested and recorded.
  - Verification: Restore drill.
  - Priority: Critical.

- [ ] **P12-004 — Run performance and release checks**
  - Scope: Load tests, performance budgets, operational dashboards, runbooks, and release rehearsal.
  - Depends on: P12-002 and P12-003.
  - Acceptance: Performance budgets and release checklist are satisfied.
  - Verification: Load test and release rehearsal.
  - Priority: High.

### Phase exit criteria

- [ ] Security and dependency gates pass.
- [ ] Tenant isolation is tested and reviewed.
- [ ] Backup and restore are proven.
- [ ] Release and incident runbooks are complete.
- [ ] Performance budgets are documented and met.

---

## Definition of done

A task may be marked **Done** only when all applicable conditions are true:

- [ ] Implementation follows `docs/architecture/architecture-decisions.md`.
- [ ] Acceptance criteria are satisfied.
- [ ] Automated tests are present and passing.
- [ ] PostgreSQL/Testcontainers coverage exists for persistence-critical behavior.
- [ ] Security, tenant, audit, and accounting implications were reviewed.
- [ ] Database changes use reviewed Flyway migrations.
- [ ] Logs contain no secrets or unnecessary sensitive financial data.
- [ ] Documentation and configuration examples are updated.
- [ ] Verification output is recorded accurately.

## First recommended work item

Start with **P0-001**. Do not begin Sales, GRN, Returns, inventory, or accounting feature work until the persistence, tenant-isolation, authentication, audit, and journal foundations have an approved implementation path.
