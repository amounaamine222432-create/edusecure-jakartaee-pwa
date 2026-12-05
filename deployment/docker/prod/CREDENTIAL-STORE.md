# EduSecure - Elytron Credential Store

## Architecture

- WildFly 42 / Java 25
- Elytron 2.9.4.Final
- KeyStoreCredentialStore / JCEKS
- Mandatory Elytron mode in production
- Read-only credential store mounts

## Required production files

- secrets/api-elytron.env
- secrets/edusecure.cs
- secrets/edusecure-cs-password

Credential files must be owned by runtime UID 1000
with permissions 0400 or 0600.

## Application aliases

- audit-db-password
- iam-db-password
- paseto-private-key
- audit-hmac-key
- bootstrap-admin-password

## Laboratory validation

- Credential Store creation: PASS
- WildFly runtime integration: PASS
- Java credential retrieval: 5/5 PASS
- Java negative tests: 4/4 PASS
- Non-interactive provisioning: PASS
- Production service availability: PASS

## Rollback

Preserve the legacy api.env during migration.
Never overwrite previous release credentials.

## Independent audit operator

Use a separate credential store containing only:

- audit-hmac-key
- audit-checkpoint-db-password

The audit operator database account must be read-only.
Operator provisioning remains to be validated.

## Residual risks

The master password is loaded from a protected file
and exported into the WildFly process environment.

Full WAR integration, PostgreSQL connectivity,
CI validation and application rollback remain required
before production deployment.
