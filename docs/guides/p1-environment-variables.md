# P1 Environment Variables

**Purpose:** Document configuration names without storing credentials.
**Last updated:** 2026-12-05

This file documents configuration names only. It contains no real credentials.

## Local and test

| Variable | Required | Purpose | Example |
|---|---:|---|---|
| `SPRING_PROFILES_ACTIVE` | No | Selects the environment profile | `local` or `test` |
| `SERVER_PORT` | No | HTTP port for local or production startup | `8080` |

## Control-plane database (P2)

These values configure the local or production control-plane PostgreSQL database.

| Variable | Required | Purpose |
|---|---:|---|
| `CONTROL_DATABASE_URL` | Local default / production required | Control-plane PostgreSQL JDBC URL |
| `CONTROL_DATABASE_USERNAME` | Local default / production required | Control-plane database user |
| `CONTROL_DATABASE_PASSWORD` | Local required / production required | Control-plane database password |
| `CONTROL_DATABASE_POOL_MAX_SIZE` | No | Maximum control-plane connection pool size |
| `CONTROL_DATABASE_CONNECTION_TIMEOUT_MS` | No | Connection timeout in milliseconds |

The local Compose setup provides the database described in [`../operations/local-postgres-guide.md`](../operations/local-postgres-guide.md).

## Tenant database provisioning (P3)

These application properties configure how the provisioning workflow connects
to tenant databases (`luna.tenant.database.*` in `application*.yml`). Each has
a code default; they resolve environment variables as shown. Credentials reuse
the control-plane variables above and are never logged.

| Property | Environment default | Purpose |
|---|---|---|
| `luna.tenant.database.url-template` | — (code default `jdbc:postgresql://localhost:5432/%s`) | JDBC URL template; `%s` is replaced by the server-derived tenant database name |
| `luna.tenant.database.username` | `CONTROL_DATABASE_USERNAME` | User for tenant database connections |
| `luna.tenant.database.password` | `CONTROL_DATABASE_PASSWORD` | Password for tenant database connections (secret) |
| `luna.tenant.database.migrations-location` | — (code default `classpath:db/migration/tenant`) | Flyway location applied to every tenant database |

The physical tenant database name is always derived server-side from the
registry's `database_reference`; it is never accepted from client input.

Future tenant-database credentials remain separate:

| Variable | Required later | Purpose |
|---|---:|---|
| `TENANT_DATABASE_SECRET_REFERENCE` | Yes | Reference to tenant database credentials in the secret manager |

## Security placeholders for future phases

These names are reserved for the OAuth2 resource-server work in P6.

| Variable | Required later | Purpose |
|---|---:|---|
| `OAUTH2_ISSUER_URI` | Yes | Trusted identity-provider issuer |
| `OAUTH2_AUDIENCE` | Yes | Expected token audience |

## Rules

- Do not put real values in this file.
- Do not commit `.env` files containing secrets.
- Production values must come from the deployment environment or secret manager.
- A missing required production value must fail startup rather than silently use a local default.
