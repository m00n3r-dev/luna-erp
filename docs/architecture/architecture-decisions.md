# Luna ERP Architecture Decisions

**Status:** Mandatory baseline  
**Applies to:** Every contributor, coding agent, review, and deployment  
**Last updated:** 2026-12-02

This document defines the mandatory architecture and library decisions for Luna ERP. Agents must read it before changing code, dependencies, database schemas, security, tenancy, auditing, or accounting.

## 1. Project scope

Luna ERP initially covers:

- Sales
- Goods received notes (GRN)
- Returns
- Stock transfers
- Customers
- Proper journals and accounting for the MVP

The application is greenfield. There is currently no persistence, security, tenant, audit, or accounting implementation.

## 2. Non-negotiable invariants

1. Tenant isolation must never be bypassed.
2. Posted accounting journals and lines are immutable.
3. Corrections use reversal or adjustment journals linked to the original.
4. Important business actions are auditable.
5. Money uses exact decimal arithmetic, never `double` or `float`.
6. Controllers never write database rows directly.
7. Every production schema change is a reviewed migration.
8. Authorization is enforced at application-service boundaries, not only at HTTP endpoints.
9. Persistence-critical tests use real PostgreSQL behavior; H2 is not a substitute.
10. Secrets and sensitive financial payloads are never written to logs.

## 3. Runtime and build baseline

- Backend: Java Spring Boot.
- Build: Gradle Kotlin DSL.
- Database: PostgreSQL for production and integration tests.
- Java 25 remains the configured toolchain only while Spring Boot, Gradle, CI, and deployment compatibility is verified.
- Use Spring Boot dependency management. Pin direct versions only when needed and document the reason.
- Organize code by business feature, with cross-cutting platform infrastructure separated.

## 4. API and serialization

### Required libraries

- `spring-boot-starter-web` using Spring MVC.
- `spring-boot-starter-validation` using Jakarta Bean Validation.
- Jackson through Spring Boot.
- Spring Problem Details support for consistent errors.

### Rules

- Do not introduce WebFlux without a documented workload requirement.
- Use immutable request/response DTOs, preferably Java records where appropriate.
- Never expose database records directly as public API models.
- Validate input at the API boundary and enforce business invariants again in application services.
- Use explicit API versioning for incompatible contract changes.
- Propagate a correlation/request ID into logs and audit records.

## 5. Persistence and SQL

### Required libraries

- jOOQ as the primary persistence and query layer.
- HikariCP through Spring Boot for connection pooling.
- Spring transaction support and `@Transactional` at application-service boundaries.
- PostgreSQL.

### Rules

- jOOQ generated classes are the type-safe database access layer.
- Use explicit SQL and database constraints for accounting, inventory, tax, reporting, locking, and uniqueness rules.
- Do not add JPA/Hibernate as the default persistence layer.
- Do not mix JPA and jOOQ without a documented use case and transaction review.
- Use `BigDecimal` and PostgreSQL `numeric` for money with explicit scale and rounding.
- Use UTC timestamps for system events and separate business/fiscal dates where needed.
- Use idempotency keys for retriable commands that create documents or journals.

## 6. Schema migrations

### Required libraries

- Flyway for all schema migrations.
- PostgreSQL-specific Flyway support as required by the selected Flyway version.

### Rules

- Maintain versioned migrations for both the control-plane database and tenant databases.
- A new tenant receives the complete current tenant migration history before being enabled.
- Verify migration status before routing traffic to a tenant.
- Never edit an already-applied migration; add a new migration.
- Destructive migrations require a backup/rollback plan and explicit review.

## 7. Multi-tenancy: database per customer

The selected tenancy model is one separate PostgreSQL database per customer/tenant.

### Control plane

Maintain a control-plane database containing at least:

- Internal tenant ID
- Tenant status
- Database reference or secret reference
- Provisioning state
- Migration/schema state
- Created and disabled timestamps

### Request routing

Implement a custom tenant resolver and database-per-tenant routing connection provider.

- Resolve tenant only from a trusted authenticated claim or server-controlled host mapping.
- Never accept an arbitrary database name or connection URL from a client.
- Validate tenant membership before opening a tenant connection.
- Reject missing, disabled, unknown, or unauthorized tenants.
- Clear tenant context in guaranteed request cleanup.
- Prevent tenant context leakage across pooled threads, async work, scheduled jobs, and message consumers.
- Do not cache tenant credentials indefinitely; follow the deployment secret-management policy.

### Provisioning workflow

1. Register the tenant in the control plane.
2. Create or allocate the tenant database.
3. Apply the complete Flyway tenant migration history.
4. Run schema and health verification.
5. Mark the tenant active only after successful verification.

## 8. Authentication and authorization

### Required libraries

- `spring-boot-starter-security`.
- `spring-boot-starter-oauth2-resource-server` with JWT validation.
- Method-level authorization with `@EnableMethodSecurity`.

### Rules

- Prefer an external identity provider for authentication.
- Do not implement custom password storage or custom JWT issuance in the ERP API unless separately approved.
- Validate JWT issuer, audience, signature, expiry, and required claims.
- Map the identity to an internal principal containing user ID, tenant ID, and permissions.
- Validate tenant membership independently of token parsing.
- Use business permissions such as `sales.post`, `inventory.receive`, and `accounting.close_period`.
- Enforce authorization at application-service methods as well as HTTP endpoints.
- Never log tokens, passwords, or sensitive claims.

## 9. Auditing

Auditing has two separate layers.

### Operational audit log

Create an immutable tenant audit log recording, as applicable:

- Tenant ID
- Actor/user ID and service identity
- Action name
- Entity type and entity ID
- Timestamp
- Request/correlation ID
- Structured before/after values or change set, with sensitive-field redaction
- Reason/comment where required

### Financial history

Accounting journals and posting history are separate immutable business records containing source-document references, posting actor/time, status transitions, and reversal/adjustment links.

### Rules

- Do not use Hibernate Envers as the authoritative accounting history.
- Write audit events explicitly in the application transaction for important business actions.
- Normal application roles must not silently alter or delete audit records.
- Consider PostgreSQL append-only permissions/triggers for sensitive audit and journal tables after the first vertical slice is stable.

## 10. Accounting and journals

Implement double-entry accounting explicitly with:

- Chart of accounts
- Fiscal periods
- Journal headers
- Journal lines
- Debit and credit amounts
- Currency
- Source document references
- Posting and reversal
- Period closing

### Required invariants

- A posted journal has at least one debit and one credit.
- Total debits equal total credits for each currency according to the accounting model.
- Every line references a valid account.
- A journal posts only into an open fiscal period.
- A posted journal cannot be updated or deleted.
- A reversal references the original journal and creates a new balanced journal.
- Source documents and generated journals are traceable in both directions.
- Posting is atomic with its source transaction where required.
- Concurrent posting and period close use appropriate locking and isolation.
- Retries do not create duplicate journals.

Sales, GRN, Returns, and stock transfers are source documents. They create journals through explicit application services. Controllers never insert journal rows directly.

## 11. Observability and operational security

### Required libraries/capabilities

- `spring-boot-starter-actuator` with an allowlist of exposed endpoints.
- Micrometer metrics.
- OpenTelemetry-compatible tracing where supported by deployment.
- Structured logging.

### Rules

- Include correlation IDs in logs and audit records.
- Do not log credentials, tokens, payment data, or unnecessary financial payloads.
- Supply secrets through a deployment secret manager or environment mechanism, never source control.
- Distinguish application health from tenant/database readiness where appropriate.
- Add dependency vulnerability scanning and static analysis in CI.

## 12. Testing standards

### Required libraries

- `spring-boot-starter-test`.
- Testcontainers PostgreSQL.
- Testcontainers JUnit integration.
- Spring Security test support.
- ArchUnit for architecture rules.

### Required test categories

- Unit tests for domain and accounting invariants.
- PostgreSQL integration tests for migrations, constraints, SQL, locking, and transactions.
- Tenant-isolation tests proving cross-tenant access is rejected.
- Authentication and permission tests.
- Audit immutability and completeness tests.
- Journal balance, posting, reversal, period-close, and idempotency tests.
- End-to-end vertical-slice tests for business documents and generated journals.

Do not use H2 to certify PostgreSQL-specific behavior.

## 13. Package boundaries

```text
com.luna_erp.app.platform.security
com.luna_erp.app.platform.tenant
com.luna_erp.app.platform.audit
com.luna_erp.app.platform.persistence
com.luna_erp.app.accounting
com.luna_erp.app.sales
com.luna_erp.app.inventory
com.luna_erp.app.customers
```

Within each feature, separate API/controller, application service, domain rules, and persistence code. Controllers call application services. Application services coordinate transactions and domain operations.

## 14. Agent operating rules

Every agent must:

1. Read this document and `../plans/implementation-roadmap.md` before working.
2. Preserve all invariants in this document.
3. Reuse existing project conventions and shared utilities.
4. Add or update tests with behavior changes.
5. Add migrations for schema changes; never modify production schemas manually.
6. Explain a proposed deviation before implementing it.
7. Avoid dependencies that duplicate an approved capability.
8. Keep security, tenant, audit, and accounting behavior explicit and reviewable.
9. Never commit secrets, generated credentials, or customer data.
10. Report verification results accurately, including failures and skipped checks.

A deviation requires a deliberate architecture decision; convenience alone is not sufficient.
