# EduSecure - Production Readiness

## Validated preparation

- Existing production inventory.
- Resource and port inventory.
- Legacy image and configuration backup.
- PostgreSQL 17 SCRAM authentication laboratory.
- Database role and schema isolation.
- Synthetic database backup and restore.
- Three independent Elytron credential stores.
- Ten credential aliases verified.
- Internal TLS 1.3 certificate laboratory.

## Candidate configuration

Files:

- compose.candidate.yaml
- compose.database.yaml

Candidate project:

edusecure-prod-candidate

Candidate reverse proxy:

127.0.0.1:18090

Memory budget:

- API: 768 MiB
- IAM: 768 MiB
- Web: 64 MiB
- PostgreSQL: 384 MiB

Total: 1984 MiB.

This budget is provisional and requires runtime
and load validation.

## Database initialization order

Run against a newly provisioned database only:

1. bootstrap-roles.sql
2. iam-schema.sql
3. schema.sql
4. audit-operator.sql
5. isolation-tests.sql
6. permission-tests.sql

The database volume must be persistent.

Passwords must be provisioned securely and match
the corresponding Elytron credential aliases.

The bootstrap scripts are not migrations for
existing production data.

## Deployment blockers

Before activating the candidate:

- Explicit authorization from the server owner.
- Confirm legacy storage and data migration requirements.
- Provision permanent database credentials.
- Provision permanent Elytron credential stores.
- Provision permanent internal TLS certificates.
- Verify runtime UID and file permissions.
- Pin and verify immutable image references.
- Validate application JVM memory consumption.
- Initialize and test the persistent database.
- Define internal certificate renewal procedures.
- Verify candidate health and functional security.
- Prepare routing cutover and rollback.
- Back up privileged TLS and FRP configuration.
- Verify restoration of the legacy release.

Do not enable automatic Azure deployment.

Do not stop or replace the existing production
containers during preparation.

## Scope

Laboratory validation does not constitute
production deployment authorization.
