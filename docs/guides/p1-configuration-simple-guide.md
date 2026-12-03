# P1 — Configuration and Environments

**Status:** Implementation complete; production-runtime log verification remains
**Last updated:** 2026-12-03

## What is P1?

P1 is about teaching the application how to run safely in different places.

The application will run in at least three environments:

1. **Local** — used by developers on their computers.
2. **Test** — used by automated tests and CI.
3. **Production** — used by real customers.

Each environment needs different settings. For example, the local database may be on a developer's computer, while production may use a managed PostgreSQL service.

The code should stay the same. Only the configuration should change.

## Why are we doing this now?

Before adding customers, accounting, security, or tenant databases, we need a safe way to tell the application:

- Which database to use.
- Which port to run on.
- Whether the application is running locally or in production.
- Where security settings come from.
- Where Flyway migrations should run.
- Which logging and monitoring settings to use.

We must do this without putting passwords, tokens, or customer data into Git.

## Simple picture

```text
                         Start application
                                |
                                v
                    Read active environment
                  /          |             \
                 /           |              \
                v            v               v
             Local          Test          Production
                |            |               |
                v            v               v
        Local settings   Test settings   Production settings
                |            |               |
                v            v               v
        Local database   Test database   Real PostgreSQL
                                |
                                v
                    Start with safe configuration
```

The important rule is:

> The application code does not change between environments. Configuration changes instead.

## P1 tasks

### P1-001 — Create configuration profiles

**Status:** Done
**Priority:** High
**Depends on:** P0-001

We will create separate configuration files for local, test, and production.

A possible structure is:

```text
api/src/main/resources/
├── application.yml
├── application-local.yml
├── application-test.yml
└── application-prod.yml
```

### What each file means

#### `application.yml`

This contains safe settings shared by all environments.

Examples:

- Application name.
- Default server settings.
- Common JSON settings.
- Common logging format.

It must not contain passwords or private tokens.

#### `application-local.yml`

This is for development on a local computer.

Examples:

- Local server port.
- Local PostgreSQL address.
- More detailed logs for debugging.
- Local development settings.

Passwords should come from environment variables or a local untracked file, not from Git.

#### `application-test.yml`

This is for automated tests.

Examples:

- Test database connection.
- Test-specific logging.
- Test migrations.
- Short timeouts where appropriate.

The preferred database for persistence tests is PostgreSQL through Testcontainers, not H2.

#### `application-prod.yml`

This is for real deployments.

Examples:

- Production database connection supplied by the deployment environment.
- Safe logging levels.
- Production security settings.
- Actuator endpoint restrictions.

Production secrets must come from a secret manager or deployment environment.

## Configuration priority

When the application starts, settings can come from several places. A simple rule is:

```text
Safe defaults in files
        +
Environment variables / secret manager
        +
Deployment-specific values
        |
        v
Final application configuration
```

Secret values supplied by the environment should override placeholder values in configuration files.

## Settings we need

### Application settings

- Application name.
- Active profile.
- Server port.
- Graceful shutdown behavior.

### Database settings

- Database URL.
- Database username.
- Database password.
- Connection pool limits.
- Connection timeout.
- Flyway migration behavior.

### Security settings

- Identity-provider issuer URL.
- Expected JWT audience.
- Required security claim names.
- Whether insecure local shortcuts are allowed.

Security shortcuts must never be enabled in production.

### Logging settings

- Log format.
- Log level.
- Correlation/request ID field.
- Fields that must be redacted.

### Monitoring settings

- Health endpoint behavior.
- Metrics endpoint behavior.
- Trace export settings.

Only approved health and metrics endpoints should be exposed publicly.

## Secrets rule

Never put these values into source control:

- Database passwords.
- JWT signing keys.
- OAuth client secrets.
- API keys.
- Customer database credentials.
- Private certificates.

Use placeholders or environment-variable references instead.

```text
Good:
DATABASE_PASSWORD=${DATABASE_PASSWORD}

Bad:
DATABASE_PASSWORD=my-real-password
```

## P1-001 work checklist

- [x] Create the shared application configuration.
- [x] Create the local profile.
- [x] Create the test profile.
- [x] Create the production profile.
- [x] Document how to activate each profile.
- [x] Document required and future environment variables.
- [x] Keep credentials out of Git.
- [x] Configure safe server settings.
- [x] Configure profile-specific logging.
- [x] Add a test that starts the application with the test profile.
- [x] Confirm the test profile does not require real production secrets.
- [x] Add production fail-fast validation for required security settings.
- [x] Configure production structured console logging.
- [x] Add a safe example environment file if needed, such as `.env.example`.

Database and Flyway settings are intentionally reserved for later persistence phases because the application does not yet have a datasource or migration dependency.

## P1-002 — Structured logging and correlation IDs

**Status:** Done
**Priority:** High
**Depends on:** P1-001

This task makes it possible to follow one request through the application.

For example, when a user creates a sale, the same request ID should appear in:

- The API log.
- The security log.
- The database/audit log.
- Any error message.
- Future tracing information.

### What is a correlation ID?

A correlation ID is a short unique ID attached to one request.

```text
User request
    |
    |  Correlation ID: req-123
    v
API -> Service -> Database -> Audit log
        req-123    req-123     req-123
```

If something goes wrong, we can search for `req-123` and understand what happened.

### Logging rules

Logs must:

- Use a consistent structured format.
- Include timestamp, level, service, and correlation ID.
- Include tenant ID only when it is already trusted and safe to log.
- Include user ID only when appropriate.
- Never include passwords, access tokens, private keys, or full sensitive financial payloads.

### P1-002 work checklist

- [x] Create or reuse a request correlation ID filter/interceptor.
- [x] Accept a safe incoming request ID or generate one.
- [x] Return the correlation ID in the response headers.
- [x] Put the correlation ID into the logging context.
- [x] Clear the logging context after every request.
- [x] Add sensitive-field redaction utility and tests.
- [x] Use configured production structured console logging.
- [x] Add tests for correlation ID behavior and sensitive-value sanitization.
- [ ] Verify emitted production log records in the deployment runtime.

## What happens after P1?

After P1 is complete:

1. Developers can start the application with a clear local profile.
2. Automated tests can start with a separate test profile.
3. Production can provide its settings without changing application code.
4. Secrets are not stored in the repository.
5. Every request can be traced using a correlation ID.
6. We have a safe foundation for tenant databases and security.

Then we move to **P2 — Control-plane tenant registry**.

P2 will create the place where Luna ERP remembers which customer exists and where that customer's database is located.

## How we know P1 is finished

P1 is finished only when all of these are true:

- [ ] Local profile starts successfully.
- [ ] Test profile starts successfully.
- [ ] Production configuration has documented required variables.
- [ ] No secret is committed to Git.
- [ ] Database settings are profile-specific and validated.
- [ ] Flyway configuration is ready for the next phase.
- [ ] Correlation IDs are visible in request responses and logs.
- [ ] Sensitive values are redacted.
- [ ] Tests pass.
- [ ] The configuration behavior is documented for the next agent.

## Important: what P1 does not do

P1 does **not** yet:

- Create customer databases.
- Implement tenant routing.
- Implement login.
- Implement JWT authorization.
- Create accounting tables.
- Create sales or inventory features.

Those are later phases. P1 only creates the safe configuration and logging foundation that those phases will use.
