# Local PostgreSQL Development Guide

**Purpose:** Start the Luna ERP control-plane PostgreSQL database with a project-managed Compose file.  
**Status:** P2 implementation guide  
**Last updated:** 2026-12-05

## What this provides

This setup starts one local PostgreSQL database for the Luna ERP control plane.

It is for development only. It does not create customer databases and it is not a production deployment.

```text
Luna ERP API  --->  PostgreSQL control-plane database
                         |
                         +-- tenant registry
                         +-- future provisioning state
```

## Requirements

Use either:

- Podman with Compose support, or
- Docker with Docker Compose.

The repository does not require the Docker command specifically. Podman can run the same Compose definition when Compose support is installed.

## First-time setup

From the repository root:

```bash
cp infra/postgres/.env.example infra/postgres/.env
```

Edit `infra/postgres/.env` and replace the local password value. Never commit this file.

The `.env` file contains local credentials. It is ignored by Git.

## Start PostgreSQL

Using Podman Compose:

```bash
podman compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml up -d
```

Using Docker Compose:

```bash
docker compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml up -d
```

You can also open the Compose file with Podman Desktop or Docker Desktop and start the `postgres` service through the UI.

## Check health

Using Podman:

```bash
podman compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml ps
```

Using Docker:

```bash
docker compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml ps
```

The PostgreSQL service should report a healthy status after startup.

## Stop PostgreSQL

Stopping keeps the named volume and local data:

```bash
podman compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml down
```

Use `docker compose` instead if Docker is installed.

## Delete local database data

This permanently deletes the local PostgreSQL volume and all local database data:

```bash
podman compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml down -v
```

Only do this when you intentionally want a fresh local database.

## Connection values

The application will use these local values in later P2 setup:

| Setting | Local value source |
|---|---|
| Host | `localhost` |
| Port | `CONTROL_DATABASE_PORT`, default `5432` |
| Database | `CONTROL_DATABASE_NAME` |
| Username | `CONTROL_DATABASE_USERNAME` |
| Password | `CONTROL_DATABASE_PASSWORD` |

Do not put these values directly into committed production configuration.

## Important safety rules

- This database is local development infrastructure only.
- Do not use a production password in the local `.env` file.
- Do not commit `.env`.
- Do not commit PostgreSQL data volumes.
- Do not put customer database credentials in this Compose file.
- P2 creates only the control-plane database.
- Customer database provisioning belongs to P3.
- Tenant request routing belongs to P5.

## Troubleshooting

### Port 5432 is already in use

Choose another local port in `infra/postgres/.env`:

```text
CONTROL_DATABASE_PORT=55432
```

Then use port `55432` in the application configuration.

### The service is unhealthy

Check the service logs:

```bash
podman compose --env-file infra/postgres/.env -f infra/postgres/compose.yaml logs postgres
```

Confirm that the username, password, and database name are present in `.env`.

### Compose command is unavailable

Podman itself may be installed without a Compose provider. On Fedora, install the `podman-compose` provider:

```bash
sudo dnf install podman-compose
```

Then `podman compose ...` uses `podman-compose` automatically. Alternatively, install/configure a Compose provider through Podman Desktop, or use Docker Desktop. Do not replace the project Compose file with an ad-hoc command.

When pulling the `postgres` image for the first time, Podman asks which registry to use for the short name. Select `docker.io/library/postgres` — that is the official image; Fedora and Red Hat registries do not host it.
