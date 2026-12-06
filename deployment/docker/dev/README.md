# EduSecure - Isolated DEV Runtime

## Architecture

- Java 25
- Jakarta EE 11
- WildFly 42
- Separate API and IAM instances
- PWA hosted by WildFly
- PostgreSQL 17
- Nginx reverse proxy

## Network isolation

The development environment uses a dedicated
Docker Compose project named edusecure-split-dev.

Only the reverse proxy exposes a host port:

127.0.0.1:18090

API, IAM and PostgreSQL are not exposed directly.

Development hostnames:

- app.edusecure.local
- api.edusecure.local
- iam.edusecure.local

## Security

- Dedicated DEV properties profile.
- Separate API and IAM runtime credentials.
- Independent PostgreSQL roles and schemas.
- Random Ed25519 signing keys.
- Random HMAC audit key.
- Random internal service token.
- Dedicated internal certificate authority.
- IAM HTTPS with TLS 1.3.
- Internal endpoint filtering.
- No production credentials.

DEV environment files use permissions 600
and are generated outside the Git repository.

Environment-based secrets are permitted only
for isolated development and testing.

Production continues to require Elytron.

## Automated acceptance

The dev-runtime.yml GitHub Actions workflow:

1. Builds all Maven components.
2. Packages the three WAR artifacts.
3. Generates temporary credentials and TLS certificates.
4. Builds the three independent development images.
5. Starts a disposable PostgreSQL database.
6. Initializes restricted database roles.
7. Starts API, IAM and the PWA reverse proxy.
8. Verifies effective development profiles.
9. Runs REST authorization and isolation tests.
10. Checks document count across container restart.
11. Removes temporary containers and volumes.

## Current limitations

The acceptance workflow runs on an isolated
GitHub-hosted runner.

The local browser-facing reverse proxy uses
HTTP on loopback. Internal IAM uses HTTPS.

Local browser HTTPS and complete PWA browser
validation remain additional acceptance tasks.

Database persistence count verification does
not replace functional verification after restart.

Production deployment is not enabled by this workflow.

Never use production credentials in DEV.
Never start this test stack against production data.
