# P1 Environment Variables

**Purpose:** Document configuration names without storing credentials.
**Last updated:** 2026-12-03

This file documents configuration names only. It contains no real credentials.

## Local and test

| Variable | Required | Purpose | Example |
|---|---:|---|---|
| `SPRING_PROFILES_ACTIVE` | No | Selects the environment profile | `local` or `test` |
| `SERVER_PORT` | No | HTTP port for local or production startup | `8080` |

## Database placeholders for future phases

These names are reserved for the database work in P2–P5. They are not used by the current P1 application yet.

| Variable | Required later | Purpose |
|---|---:|---|
| `CONTROL_DATABASE_URL` | Yes | Control-plane PostgreSQL JDBC URL |
| `CONTROL_DATABASE_USERNAME` | Yes | Control-plane database user |
| `CONTROL_DATABASE_PASSWORD` | Yes | Control-plane database password |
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
