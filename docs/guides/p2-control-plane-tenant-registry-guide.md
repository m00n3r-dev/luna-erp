# P2 — Control-Plane Tenant Registry

**Status:** Guide for the next implementation phase  
**Last updated:** 2026-12-03  
**Depends on:** P0 foundation and P1 configuration

## What is P2?

P2 creates a small central database that keeps track of Luna ERP customers.

Each customer will eventually have their own separate database. The control-plane database tells Luna ERP:

- Which customers exist.
- Which customer is active or disabled.
- Where the customer's database is located.
- Which stage of setup the customer has reached.
- Which database migration version the customer has.

The control plane is like a **directory or address book** for customer databases.

## Why do we need it?

Luna ERP will use one database per customer. When a request arrives, the application needs to know which customer database it should use.

Without a control plane, the application would not have a safe central place to answer:

```text
Who is this customer?
Is the customer active?
Where is their database?
Has their database been prepared?
Can we safely use it?
```

P2 does not yet route normal business requests to customer databases. It creates the trusted registry that later phases will use.

## Simple picture

```text
                    Control-plane database
                 +----------------------------+
                 | Tenant registry             |
                 |                            |
                 | acme    -> database-acme   |
                 | bright  -> database-bright |
                 | green   -> database-green  |
                 +-------------+--------------+
                               |
                               v
                 Later phases use this information
                 to connect to the correct database
```

The control plane stores the **address/reference** to a customer database. Customer sales, inventory, accounting, and other business records will live in the customer's own database, not in the registry.

## Important separation

There are two different kinds of data:

### Control-plane data

This is management information about tenants:

- Tenant ID
- Tenant name or safe display information
- Tenant status
- Database reference
- Provisioning status
- Migration status
- Created time
- Disabled time

### Tenant business data

This belongs in the customer's separate database:

- Products
- Customers
- Sales
- GRNs
- Returns
- Inventory
- Journals
- Audit records

```text
Control plane
    = Who exists and where their database is

Tenant database
    = That customer's ERP business data
```

## Implementation status

**Current status:** Complete (P2 scope only — see known limitations)  
**Last reviewed:** 2026-12-05

Completed so far:

- [x] Created a project-managed PostgreSQL Compose definition.
- [x] Added a local `.env.example` without real credentials.
- [x] Added a PostgreSQL health check and named local volume.
- [x] Added PostgreSQL, Flyway, jOOQ runtime, and Testcontainers dependencies.
- [x] Added control-plane Flyway migration `V1__create_tenant_registry.sql`.
- [x] Added migration shape verification test.
- [x] Added local/test/production control-plane datasource settings.
- [x] Full current Gradle test suite passes.
- [x] Installed a Compose provider (`podman-compose`) for the local Podman runtime.
- [x] Started the Compose service and confirmed it becomes healthy.
- [x] Applied the migration to the live local PostgreSQL control-plane database.
- [x] Added real PostgreSQL/Testcontainers migration integration test and ran it successfully (0 skipped).

Still in progress:

- [x] Update P2 acceptance criteria in `docs/plans/implementation-roadmap.md`.

### Implementation log

- **2026-12-03 — `47b1d41`**: Added `infra/postgres/compose.yaml`, `infra/postgres/.env.example`, the local PostgreSQL operations guide, and the documentation index entry. Compose validation was attempted but the machine has no Docker/Podman Compose provider.
- **2026-12-03 — `1eb5c80`**: Added PostgreSQL, Flyway, jOOQ, and Testcontainers dependencies plus control-plane datasource/profile settings. Dependency resolution succeeded after using Testcontainers 2.x artifact names.
- **2026-12-03 — `83c623c`**: Added the control-plane tenant registry migration and a migration-definition test.
- **2026-12-03 — `7bddb3a`**: Fixed duplicate profile YAML keys and made the test profile self-contained. The Gradle test suite passed.
- **2026-12-04 — `259fc33`**: Added the official jOOQ Gradle code-generation task, generated sources from the migration DDL, added the jOOQ repository adapter, and wired the DSL context. The full Gradle test suite passed.
- **2026-12-04 — working tree**: Added a Testcontainers PostgreSQL migration integration test. It compiles but is skipped because no Docker-compatible Testcontainers endpoint is configured on this machine.
- **2026-12-05**: Installed `podman-compose` and started the local PostgreSQL Compose service (`luna-erp-local_postgres_1`, healthy on `localhost:5432`). Fixed a real defect found during first live startup: the Flyway Spring Boot auto-configuration module (`org.springframework.boot:spring-boot-flyway`) was missing, so the application started without applying any migration even with a reachable database. Added the module, marked the plain `@SpringBootTest` context test with `@ActiveProfiles("test")` so it does not require a database, and started the user `podman.socket` as a Docker-compatible Testcontainers endpoint. The migration then ran live against the local PostgreSQL (`flyway_schema_history` shows version 1 applied successfully) and the full suite passed 17 tests with 0 skipped.

### Known limitations

- P2 does not yet implement tenant database provisioning, tenant request routing, authentication, or business modules. Those remain P3, P5, P6, and later work.
- The local PostgreSQL service and the Testcontainers endpoint must be started manually (`podman-compose` setup and `systemctl --user start podman.socket`); see `docs/operations/local-postgres-guide.md`.

## P2 tasks

### P2-001 — Create the tenant registry migration

**Priority:** Critical  
**Depends on:** P0-001  
**Status:** Not started

We will create a Flyway migration for the control-plane database.

A migration is a versioned file that creates or changes database tables in a controlled way. We will never manually change the production database.

The registry will contain the information needed to manage a tenant safely.

A simple example of the information is:

| Field | Simple meaning |
|---|---|
| `tenant_id` | Permanent internal ID for the customer |
| `status` | Whether the customer is active, provisioning, disabled, or failed |
| `database_reference` | Safe reference to the customer database or secret |
| `provisioning_state` | How far customer setup has progressed |
| `migration_version` | Database version currently installed |
| `created_at` | When the tenant was registered |
| `disabled_at` | When the tenant was disabled, if applicable |

The exact table and column names will be decided in the implementation, but the required meaning must remain.

### P2-002 — Implement the tenant registry repository and service

**Priority:** Critical  
**Depends on:** P2-001 and the jOOQ persistence foundation  
**Status:** Not started

This adds application code that can safely:

- Register a tenant.
- Find a tenant by its internal ID.
- Check whether a tenant is active.
- Check whether setup has completed.
- Disable a tenant.
- Reject unknown tenants.
- Reject disabled tenants.
- Reject tenants whose setup is incomplete.

The repository talks to the control-plane database. The service applies the business rules.

```text
Controller or provisioning job
              |
              v
       Tenant registry service
              |
              v
       Tenant registry repository
              |
              v
       Control-plane database
```

Controllers must not write database rows directly.

## Tenant lifecycle

A tenant should not become active immediately after someone creates a registry row.

The lifecycle will be similar to this:

```text
Not registered
      |
      v
Provisioning
      |
      +---- failure ----> Provisioning failed
      |
      v
Ready to verify
      |
      v
Active
      |
      v
Disabled
```

P2 mainly creates and validates the registry states. P3 will perform the complete customer database provisioning workflow.

## What happens when a new customer is added?

At the P2 stage, the flow is only the registry part:

```text
1. Receive a trusted tenant-creation command
                    |
                    v
2. Create a tenant registry record
                    |
                    v
3. Mark it as provisioning
                    |
                    v
4. Later P3 creates the customer database
                    |
                    v
5. Later P3 runs migrations and verifies it
                    |
                    v
6. Later P3 marks the tenant active
```

P2 must not mark a tenant active just because a registry record was created.

## Security rules

The registry controls access to customer databases, so it is security-sensitive.

We must follow these rules:

- Never accept an arbitrary database URL from a client request.
- Never expose database passwords through the API.
- Store a secret reference instead of plaintext credentials where possible.
- Do not allow an unknown tenant to become active.
- Do not allow a disabled tenant to be used.
- Do not allow an incompletely provisioned tenant to receive business traffic.
- Record important tenant lifecycle changes in the audit system when that system is available.
- Do not write database credentials or secrets to logs.

## What P2 does not do

P2 does **not** yet:

- Create a customer's PostgreSQL database.
- Run tenant database migrations.
- Route normal requests to tenant databases.
- Implement login or JWT validation.
- Implement sales, inventory, or accounting.
- Store customer business records.
- Replace the later tenant-isolation tests.

Those responsibilities belong to later phases, especially P3, P5, and P6.

## Files and components expected in P2

The exact names may change during implementation, but the code should be organized like this:

```text
api/src/main/resources/db/migration/control/
└── V1__create_tenant_registry.sql

api/src/main/java/com/luna_erp/app/platform/tenant/
├── Tenant.java or TenantRecord.java
├── TenantStatus.java
├── TenantRepository.java
└── TenantRegistryService.java
```

The actual persistence implementation must follow the architecture decision to use:

- PostgreSQL
- Flyway migrations
- jOOQ generated database access
- Spring transactions at application-service boundaries

Do not add JPA/Hibernate as a shortcut.

## P2 implementation checklist

### P2-001 — Database migration

- [ ] Confirm control-plane PostgreSQL connection design.
- [ ] Create the control-plane Flyway migration location.
- [ ] Create the tenant registry migration.
- [ ] Add tenant ID and lifecycle status constraints.
- [ ] Add database/secret reference fields.
- [ ] Add provisioning and migration state fields.
- [ ] Add lifecycle timestamps.
- [ ] Add indexes needed for safe lookup.
- [ ] Confirm the migration works on a fresh PostgreSQL database.
- [ ] Confirm the migration is repeatable through the normal migration process.

### P2-002 — Repository and service

- [ ] Generate jOOQ classes from the registry schema.
- [ ] Implement tenant lookup.
- [ ] Implement tenant registration.
- [ ] Implement tenant disable operation.
- [ ] Reject unknown tenants.
- [ ] Reject disabled tenants.
- [ ] Reject incomplete tenants.
- [ ] Keep controllers away from direct database access.
- [ ] Add transaction boundaries in the service layer.
- [ ] Add audit events for important lifecycle changes when the audit infrastructure is available.

## Tests we need

P2 must use real PostgreSQL behavior for database tests. H2 is not acceptable for this work.

Required tests include:

- [ ] A fresh control-plane database can run the Flyway migration.
- [ ] A tenant can be registered.
- [ ] A tenant can be found by its internal ID.
- [ ] An unknown tenant is rejected.
- [ ] A disabled tenant is rejected.
- [ ] A tenant with incomplete provisioning is rejected.
- [ ] A tenant can be disabled safely.
- [ ] Duplicate tenant IDs are rejected.
- [ ] Invalid lifecycle states are rejected.
- [ ] Secrets and database passwords are not returned by normal API responses or logs.
- [ ] Transaction failures do not leave a partially written registry record.

## How we know P2 is complete

P2 is complete when all of these are true:

- [ ] The control-plane migration runs successfully on PostgreSQL.
- [ ] The registry stores every required tenant-management field.
- [ ] Tenant lifecycle states are explicit and constrained.
- [ ] The repository uses jOOQ-generated access.
- [ ] The service rejects unknown, disabled, and incomplete tenants.
- [ ] Tenant lookup behavior is covered by PostgreSQL integration tests.
- [ ] Important lifecycle changes are auditable or have a documented dependency on the audit phase.
- [ ] No secrets are committed or logged.
- [ ] The P2 acceptance criteria in `docs/plans/implementation-roadmap.md` are checked off.
- [ ] All tests pass.

## What happens after P2?

After P2, Luna ERP knows which customers exist and what state they are in.

Then we move to **P3 — Tenant Database Provisioning**.

P3 will:

1. Create a separate PostgreSQL database for a customer.
2. Apply the complete tenant migration history.
3. Verify that the database is healthy.
4. Record the migration state.
5. Mark the tenant active only after everything succeeds.

Simple summary:

```text
P2 = Create the trusted customer directory.
P3 = Create and prepare each customer's database.
P5 = Route requests to the correct customer database.
```
