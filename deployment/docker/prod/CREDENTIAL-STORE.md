# EduSecure - Elytron Credential Store

## Runtime architecture

- WildFly 42 / Java 25
- Elytron 2.9.4.Final
- KeyStoreCredentialStore / JCEKS
- Mandatory Elytron mode in production
- Read-only credential file mounts

## Required production files

- secrets/api-elytron.env
- secrets/edusecure.cs
- secrets/edusecure-cs-password

Credential files must be owned by runtime UID 1000
with permissions 0400 or 0600.

Never commit credential files to Git.

## Application credential aliases

- audit-db-password
- iam-db-password
- paseto-private-key
- audit-hmac-key
- bootstrap-admin-password

## Master password protection

WildFly retrieves the master password through an Elytron
COMMAND credential reference.

The reader script is owned by root:root with mode 0555.

The master password is not exported into the WildFly process
environment or passed as a command-line argument.

Production startup rejects plaintext application secrets
and plaintext master password injection.

## Independent audit operator

The operator uses an independent credential store with
a different master password and only two aliases:

- audit-checkpoint-db-password
- audit-hmac-key

The HMAC key must match the application audit key.

The PostgreSQL edusecure_auditor role has only the required
schema USAGE and SELECT privileges on audit_event within
the edusecure schema.

Apply deployment/postgresql/audit-operator.sql after
securely provisioning a dedicated database login.

The operator must not receive the application credential store.

Trusted checkpoints must be retained outside the application
host and database, using independent immutable storage.

Never reset an existing audit chain to genesis.

## Laboratory validation

- Native Elytron COMMAND credential reference: PASS
- Application credential aliases: 5/5 PASS
- Wrong master password: rejected
- Missing master password: rejected
- Independent auditor credential aliases: 2/2 PASS
- Auditor SELECT permission: PASS
- Six prohibited SQL operations: rejected

## Automated CI validation

The CI workflow provisions disposable application and audit
credential stores, then exercises the actual production image.

Additional checks cover:

- Absence of plaintext secret variables in Java process environment
- Independent JDBC authentication
- Audit HMAC chain verification
- Checkpoint creation
- Rejection of tampered audit events

These additional integration checks require a successful CI run.

## Rollback

Preserve the legacy api.env during the migration window.
Keep previous release configuration and credential backups
protected until rollback validation is complete.

## Residual risks and operational requirements

Privileged host access or application process compromise
can still expose credential files and in-memory secrets.

HMAC verification requires access to the symmetric audit key.

Independent immutable checkpoint storage is not provisioned
by this repository.

Production deployment and rollback must be validated separately.
