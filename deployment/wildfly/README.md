# EduSecure - DEV and PROD configuration

## Architecture

EduSecure uses Java 25, Jakarta EE 11 and WildFly 42.

The business API and IAM run in separate WildFly
instances. The PWA is packaged as an independent WAR.

## Environment profiles

- DEV: dev/edusecure-dev.properties
- PROD: prod/edusecure-prod.properties

These files contain non-confidential settings only.

| Setting | DEV | PROD |
|---|---|---|
| Environment | dev | prod |
| Storage | PostgreSQL | PostgreSQL |
| Secret mode | Local environment | Elytron |
| TLS policy | TLS 1.3 | TLS 1.3 |
| API hostname | api.edusecure.local | api.edusecure.tech |
| IAM hostname | iam.edusecure.local | iam.edusecure.tech |
| PWA hostname | app.edusecure.local | www.edusecure.tech |
| PWA caching | Static only | Static only |

## Profile validation

From the repository root:

```bash
python3 deployment/wildfly/bin/validate-properties.py \
    deployment/wildfly/dev/edusecure-dev.properties dev

python3 deployment/wildfly/bin/validate-properties.py \
    deployment/wildfly/prod/edusecure-prod.properties prod
```

## Shell automation

The profile launcher requires Python 3 and JBOSS_HOME.

```bash
deployment/wildfly/bin/start-profile.sh dev
```

WildFly loads the selected properties through its
-P command-line option.

This launcher requires independently provisioned
databases, certificates, application credentials
and deployed WAR files.

## Production enforcement

Both production WildFly images embed the PROD profile.

The profile and its SHA-256 manifest are owned by root
and are not writable by the application user.

Production entrypoints reject invalid profiles,
conflicting environment variables, plaintext secrets
and non-PostgreSQL storage.

Secrets remain in independent Elytron Credential Stores.

The profile checksum is complementary to image digest
verification and artifact attestation.

## Application integration

RuntimeConfiguration resolves non-confidential Java
settings and rejects conflicting environment values.

Currently connected application settings:

- PostgreSQL storage mode.
- Internal IAM HTTPS URL.
- Secret provider mode.

TLS, virtual hosts, ports and cache enforcement also
depend on WildFly, Elytron, Docker and Nginx configuration.

## Local validation

- 16/16 properties validation tests.
- 10/10 Java configuration tests.
- 24/24 WildFly admin-only property checks.
- 13/13 Maven reactor components built successfully.
- Existing production containers preserved.

## CI acceptance

GitHub Actions verifies:

- Effective production properties in API and IAM.
- Rejection of unsafe production profiles.
- Existing REST security and PostgreSQL tests.
- TLS, PWA, credential isolation and audit integrity.

## Remaining deployment requirements

The full split DEV application stack requires
end-to-end validation.

Public API and IAM DNS and TLS routing require
separate production activation.

Production deployment remains disabled until explicitly
authorized.

No existing Azure production service is modified
by these configuration changes.
