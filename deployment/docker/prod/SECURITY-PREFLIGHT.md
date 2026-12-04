# EduSecure production security preflight (no production deployment authorized)

The production image uses WildFly 42 / Java 25, sets integrated-jaspi=false, and
registers a PostgreSQL JDBC driver from the verified CI WAR. A runtime CLI configures
non-JTA `java:/jdbc/EduSecureDS` using environment expressions. This configuration
has **not yet** passed a production-image end-to-end test; only the separate
CI WildFly configuration has passed REST tests.

Before *any* deployment, provision `/home/<deploy-user>/edusecure-prod/secrets/api.env`
on the Azure host (directory 0700, file 0600; never commit or show secrets).
The existing `~/edusecure-prod/.env` is managed by the deployment script and
must not contain credentials. The API container receives the separate file via
Docker Compose `env_file`. It must contain all these names:

```
EDUSECURE_STORAGE=postgres
EDUSECURE_DB_URL=<identity PostgreSQL JDBC URL>
EDUSECURE_DB_USER=<identity application role>
EDUSECURE_DB_PASSWORD=<identity role secret>
EDUSECURE_BOOTSTRAP_ADMIN_EMAIL=<approved initial admin email>
EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD=<unique strong initial secret>
EDUSECURE_PASETO_PRIVATE_KEY=<Ed25519 PKCS8 DER, base64>
EDUSECURE_PASETO_PUBLIC_KEY=<Ed25519 X509 DER, base64>
EDUSECURE_AUDIT_KEY=<random stable 32+ bytes, base64>
EDUSECURE_AUDIT_JDBC_URL=<audit JDBC URL>
EDUSECURE_AUDIT_DB_USER=<restricted audit application role>
EDUSECURE_AUDIT_DB_PASSWORD=<audit role secret>
```

Use a secret manager / protected channel and never copy real values into CI logs.
Docker administrators can inspect container environment; file permissions alone
do not protect secrets from Docker/host administrators. Rotate compromised keys.

Prepare the PostgreSQL server **separately**: a durable DB, migrations under
an administrator account, `edusecure_app` with only SELECT/INSERT on
`edusecure.document` and `edusecure.audit_event`; avoid ADMIN/OWNER privileges
for the audit role. IAM needs its own identity role and existing public tables.
Confirm network connectivity and TLS, recovery backups, immutable audit key,
trusted checkpoints and a rollback process. No database migration is performed
by this branch.

Before any release, validate the *production* image with an ephemeral test
PostgreSQL instance and the `EDUSECURE_STORAGE=postgres` mode. Existing REST CI
runs memory mode, so it cannot prove production datasource behavior. Review
health checks beyond `/api/health` and authorization status codes. Do not run
`deploy-azure-prod.yml` before explicit change approval.
