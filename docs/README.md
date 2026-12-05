# Luna ERP Documentation

This directory contains the product vision, architecture decisions, implementation plans, guides, and operational references for Luna ERP.

All agents must follow the documentation rules in [`../AGENTS.md`](../AGENTS.md).

## Start here

1. [`vision.md`](vision.md) — product purpose and initial business scope.
2. [`architecture/architecture-decisions.md`](architecture/architecture-decisions.md) — mandatory technology and architecture rules.
3. [`plans/implementation-roadmap.md`](plans/implementation-roadmap.md) — implementation order, dependencies, and acceptance criteria.

## Documentation categories

### Architecture

Stable decisions that affect the system design, libraries, security, tenancy, auditing, accounting, persistence, and testing.

- [`architecture/architecture-decisions.md`](architecture/architecture-decisions.md)

### Plans

Roadmaps and implementation trackers. These describe what should be built and in what order.

- [`plans/implementation-roadmap.md`](plans/implementation-roadmap.md)

### Guides

Plain-language explanations and phase-specific instructions.

- [`guides/p1-configuration-simple-guide.md`](guides/p1-configuration-simple-guide.md)
- [`guides/p1-environment-variables.md`](guides/p1-environment-variables.md)
- [`guides/p2-control-plane-tenant-registry-guide.md`](guides/p2-control-plane-tenant-registry-guide.md)
- [`guides/p3-tenant-provisioning-guide.md`](guides/p3-tenant-provisioning-guide.md)
- [`guides/p4-jooq-persistence-guide.md`](guides/p4-jooq-persistence-guide.md)
- [`guides/p5-tenant-routing-guide.md`](guides/p5-tenant-routing-guide.md)

### Operations

Deployment, backup, recovery, incident response, monitoring, and support procedures belong here.

- [`operations/local-postgres-guide.md`](operations/local-postgres-guide.md)

### Reference

API contracts, configuration reference, database reference, and generated technical reference belong here.

- [`reference/jooq-codegen.md`](reference/jooq-codegen.md)

## Documentation rules

- Use lowercase kebab-case filenames.
- Put each document in the category that matches its purpose.
- Do not create random Markdown files directly under `docs/`.
- Update this index whenever documentation is added, moved, renamed, or deleted.
- Keep one authoritative source for each decision or procedure.
- Update relative links after moving files.
- Include a title, purpose/status, and last-updated date in maintained project documents.
