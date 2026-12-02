# Agent Instructions

These rules apply to every agent working in this repository.

## Required reading

Before changing code, documentation, dependencies, database schemas, security, tenancy, auditing, or accounting, read:

1. `docs/architecture/architecture-decisions.md`
2. `docs/plans/implementation-roadmap.md`
3. The relevant guide under `docs/guides/`

## Documentation organization

Keep documentation organized by purpose:

```text
docs/
├── README.md                         # Documentation index and navigation
├── vision.md                         # Product vision and business scope
├── architecture/                     # Stable architecture and design decisions
├── plans/                            # Roadmaps, implementation plans, and trackers
├── guides/                           # Human-readable how-to and phase guides
├── operations/                       # Runbooks, deployment, recovery, and support
└── reference/                        # API, configuration, database, and technical reference
```

### Placement rules

- Put mandatory architecture decisions in `docs/architecture/`.
- Put implementation roadmaps and task plans in `docs/plans/`.
- Put simple explanations and phase guides in `docs/guides/`.
- Put deployment, backup, restore, incident, and operational procedures in `docs/operations/`.
- Put API contracts, configuration reference, database reference, and generated technical reference in `docs/reference/`.
- Keep `docs/vision.md` at the root of `docs/` as the product-level entry point.
- Do not create random Markdown files directly under `docs/` unless they are an intentional top-level entry point.
- Use lowercase kebab-case filenames, for example `tenant-provisioning-guide.md`.
- Do not duplicate the same policy in multiple documents. Link to the authoritative document instead.
- Update `docs/README.md` whenever a document is added, moved, renamed, or deleted.
- Update relative links whenever files move.
- Every document must have a title, status or purpose, and last-updated date when it is a maintained project document.
- Every implementation guide must identify dependencies, steps, verification, and completion criteria.

## Documentation authority

- `docs/architecture/` is authoritative for architecture decisions.
- `docs/plans/` is authoritative for implementation order and task status.
- `docs/guides/` explains how to perform work but must not contradict architecture decisions.
- `docs/operations/` is authoritative for operational procedures.
- If two documents conflict, stop and report the conflict; do not silently choose one.

## Agent change rules

- Preserve the invariants in the architecture decisions document.
- Add or update documentation when behavior, configuration, dependencies, or architecture changes.
- Add or update tests with code changes.
- Use Flyway migrations for database schema changes.
- Never commit secrets, credentials, customer data, generated build output, or local environment files.
- Never mark a roadmap task complete without passing its acceptance criteria and verification checks.
- Keep commits small and meaningful.
- Report commands run, tests passed or failed, and known blockers accurately.
