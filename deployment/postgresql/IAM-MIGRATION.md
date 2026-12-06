# IAM schema migration

## Status

Candidate migration. Not approved for production.

## Mandatory prerequisites

- Explicit deployment authorization.
- Stop all legacy IAM writers during the migration window.
- Verified PostgreSQL backup.
- Tested database restoration.
- Inventory existing role memberships and grants.
- Verify legacy tables, constraints and indexes.
- Validate the migration against a disposable database.
- Validate compatibility with the new IAM WildFly image.
- Provision independent API and IAM Credential Stores.

## Migration properties

- Single PostgreSQL transaction.
- Bounded lock and statement waiting time.
- Existing tables moved without copying rows.
- Existing primary keys, indexes and foreign keys preserved.
- Table ownership transferred to the migration administrator.
- Restricted IAM application privileges.
- Active administrator invariant checked.

## Rollback

A failed SQL transaction is rolled back by PostgreSQL.

A committed schema migration requires a separately tested
database rollback procedure before restoring the legacy
application.

Rolling back Docker images alone is not sufficient.

Never run the migration automatically from an application
entrypoint or ordinary CI/CD deployment.
