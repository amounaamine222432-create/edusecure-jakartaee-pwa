# Audit, REST errors and persistence

## Scope and architecture

The existing Java 25 / Jakarta EE 11 reactor is preserved. `edusecure-security`
contains the typed audit contract and HMAC chain; `edusecure-persistence` contains
JDBC repositories and checkpoint tooling; `edusecure-api` wires these components
into existing document issuance and verification. Existing role annotations are
unchanged. No deployment workflow or IAM implementation has been replaced.

The default remains **volatile memory for compatibility with the existing development
configuration**. Production must explicitly set `EDUSECURE_STORAGE=postgres` and
provide the audit key and datasource. Missing required settings in postgres mode
cause initialization to fail rather than falling back to memory. The memory mode
is not suitable for production or durable auditing.

## Audit design and threat model

Events have a monotonically increasing sequence, UTC instant, HMAC-pseudonymized
subject, closed action/outcome enums, optional resource UUID, previous digest and
HMAC-SHA256 digest. No request bodies, filenames, passwords, tokens or exception
messages enter the journal. Only trusted authenticated subject identifiers may be
passed; use null for anonymous users. The HMAC key must be at least 32 random bytes
and remain outside Git and the database. A database transaction advisory lock
serializes appends across application instances. The database role can only select
and insert rows, not update, delete or truncate them.

A chain detects changes, insertion, reordering and internal deletion. A trusted
external checkpoint additionally detects truncation through the checkpointed
sequence. A privileged attacker with both the key and checkpoint access is outside
this guarantee; events added after the last external checkpoint can be truncated
without detection. No claim of absolute immutability is made. Verification scans
all records in memory; large deployments need a streaming verifier and retention
policy. Key rotation requires a planned chain transition; replacing the key in
place breaks historical verification.

## Local PostgreSQL setup

1. Create a dedicated database and a non-owner login named `edusecure_app` with a
   unique password using your database administrator. Do not give it inherited
   administrator, schema-owner or table-owner privileges. In psql use
   `CREATE ROLE edusecure_app LOGIN;` then `\password edusecure_app`, and create the
   database as a separate migration owner.
2. As the migration owner, run `psql -d edusecure -v ON_ERROR_STOP=1 -f deployment/postgresql/schema.sql`.
   Run `deployment/postgresql/permission-tests.sql` the same way to check grants.
3. Install a PostgreSQL JDBC driver in WildFly (deploy the driver JAR or use a
   server-managed module) and register a non-JTA datasource named
   `java:/jdbc/EduSecureDS`. Use the actual installed driver name, JDBC URL,
   application login and a credential-store alias. Set `jta=false` because the
   audit repository uses explicit local transactions. Test the connection with
   the WildFly management CLI before deployment. Coordinate this server-specific
   setup with the infrastructure owner; existing CI/CD files remain unchanged.
4. Set `EDUSECURE_STORAGE=postgres` and
   `EDUSECURE_SECRET_MODE=elytron` in production.
   Provision the `audit-hmac-key` and `audit-db-password`
   aliases in the application Credential Store.
   Generate the HMAC key from at least 32 cryptographically
   random bytes in a protected environment.
   Never commit or print production credentials.
   Preserve the same HMAC key across restarts and nodes.
   Enable TLS for remote database connections.
   See `deployment/docker/prod/CREDENTIAL-STORE.md`.

5. Build and deploy the WAR with Java 25 and Maven: `mvn -f backend/pom.xml clean verify`.

## Independent checkpoint operator

Create a separate login with only schema USAGE and SELECT on `edusecure.audit_event`.
An independent operator must hold the latest trusted checkpoint on access-controlled,
append-only or immutable storage outside the database and application host. The
operator must have access to the HMAC key for verification. At initial provisioning
only, create a genesis checkpoint with sequence `0`, one space, and 64 zeroes.
Never reset to genesis after the chain is in use.

After building, run `AuditCheckpointCli` using Java 25
with the complete runtime classpath, including the
application modules, Elytron and PostgreSQL JDBC dependencies.

The application WAR contains runtime libraries under
`WEB-INF/lib/` and classes under `WEB-INF/classes/`.

Use an independent execution environment with:

- `EDUSECURE_SECRET_MODE=elytron`
- `EDUSECURE_AUDIT_JDBC_URL`
- `EDUSECURE_AUDIT_DB_USER=edusecure_auditor`
- `/run/secrets/edusecure.cs`
- `/run/secrets/edusecure-cs-password`

The independent Credential Store contains only:

- `audit-hmac-key`
- `audit-checkpoint-db-password`

The operator and application must share the same HMAC key,
but use independent database credentials and master passwords.

Apply `deployment/postgresql/audit-operator.sql` after
provisioning the dedicated auditor login.

Run the checkpoint CLI with the trusted checkpoint
and a new destination:

```sh
java -cp '/runtime/WEB-INF/classes:/runtime/WEB-INF/lib/*' tn.supcom.edusecure.persistence.AuditCheckpointCli /trusted/latest-checkpoint /trusted/checkpoint-next
```

The classpath assumes the WAR has been extracted under
`/runtime`.

Verification failure returns a nonzero exit status.
The destination must not already exist.

Publish successful checkpoints to independent immutable storage.
Never reset an existing chain to genesis.

This repository does not provision immutable storage.

## IAM handoff

Inject `AuditRuntime` in the future IAM API and call, for example:

```java
runtime.audit().append(authenticatedSubject, AuditChain.Action.LOGIN, null,
        AuditChain.Outcome.SUCCESS);
```

Use `FAILURE` with null subject on failed login, `DENIED` for authorization failures,
and the appropriate action for logout and role/resource changes. Do not pass raw
credentials, submitted usernames, bearer tokens or request payloads. Agree with the
IAM owner on subject identifiers, failure behavior and which component records each
event to avoid double logging. Existing document endpoints are audited by a JAX-RS
response filter; requests rejected by servlet/container security before JAX-RS are
not captured by this filter and require IAM/container integration. New endpoints
must explicitly integrate the audit service.

## REST errors

`ProblemResponses` produces RFC 9457 `application/problem+json` responses with
fixed public text, an opaque occurrence URI and `Cache-Control: no-store`.
Exception mappers cover JAX-RS web application exceptions and unexpected exceptions;
selected HTTP protocol headers are preserved. Container-generated errors before
JAX-RS require separate integration. Internal logging uses an incident UUID and
status only. No raw exception message or stack trace is returned by these mappers.

## Validation and known limits

- `bash scripts/test-audit-core.sh`: dependency-free core smoke checks (JDK 21+).
- `mvn -f backend/pom.xml clean verify`: full reactor and JUnit tests (Java 25).
- To run the PostgreSQL integration test, use a fresh **disposable** database with
  the schema and application role above, set `EDUSECURE_TEST_JDBC_URL`,
  `EDUSECURE_TEST_DB_USER`, `EDUSECURE_TEST_DB_PASSWORD`, then run Maven verify.
  The test is skipped without the URL. It checks repository recreation, audit
  integrity and rejected UPDATE/DELETE/TRUNCATE operations.
- Deploy the WAR and run `python3 scripts/test-audit-http.py` with
  `EDUSECURE_API_URL` set to the deployed API root to check REST errors.
- Issue and verify a document, restart WildFly, verify the same UUID again, then
  verify the audit chain using the independent checkpoint tool.
- In a disposable database only, use an administrator to change or delete a
  checkpointed event and confirm that checkpoint advancement fails.

In PostgreSQL mode, document issuance and its successful audit event commit in
the same local transaction. The response filter avoids recording that event twice.
For other document responses, the filter changes the status to HTTP 503 if the
audit write fails. Memory mode is volatile and is not transactional. A network
failure after commit can still cause an ambiguous client retry; idempotency is a
separate production concern. This change
persists document metadata and digests only, matching the existing service; it does
not add binary document storage or IAM user persistence. End-to-end WildFly,
PostgreSQL, container authentication and CI verification remain acceptance gates.
