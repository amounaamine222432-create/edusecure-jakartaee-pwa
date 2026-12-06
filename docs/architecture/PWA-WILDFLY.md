# EduSecure PWA hosting on WildFly 42

## Architecture

EduSecure uses Java 25, Jakarta EE 11 and WildFly 42.

Two independent WAR deployments share the same WildFly runtime:

| Deployment | Virtual host | Context |
|---|---|---|
| edusecure-pwa | edusecure-pwa-host | / |
| edusecure-api | edusecure-api-host | / |

The internal aliases are web and api.

Nginx acts exclusively as a reverse proxy.
It no longer hosts EduSecure frontend resources.

Requests under /api/ are forwarded with Host: api.
Other requests are forwarded with Host: web.

Existing REST paths and authorization rules are preserved.

## Maven packaging

The frontend source remains frontend/pwa/.

The edusecure-pwa Maven module packages public resources
into an independent WAR without duplicating source files.

## Security controls

- Content Security Policy enforced by Undertow.
- MIME sniffing protection.
- Clickjacking protection.
- Referrer Policy.
- Permissions Policy.
- Rejection of unauthorized HTTP methods on the PWA.
- Protection of WEB-INF and META-INF.
- API responses marked no-store by the reverse proxy.
- Service Worker script marked no-cache.
- Static resource cache allowlist.
- No dynamic caching of API or IAM responses.
- Removal of obsolete EduSecure caches only.

## CI/CD

GitHub Actions builds the API and PWA WAR artifacts.

Both artifacts receive provenance attestations on main push.

The production workflow verifies both attestations against
the approved repository, source reference and commit digest.

The PWA WAR public resources are compared byte-for-byte
against the repository source.

The two Docker image deployment model is preserved:

- WildFly image containing both WAR deployments.
- Nginx image providing reverse proxy functionality.

## Automated acceptance tests

- tests/verify_pwa_war.py
- tests/verify_pwa_wildfly.py
- tests/verify_pwa_browser.py

The tests cover resource integrity, HTTP routing, virtual
host isolation, security headers, MIME types, browser
Service Worker activation, cache isolation and offline access.

Runtime acceptance remains subject to successful CI execution.

## Deployment and rollback

The existing immutable image digest mechanism is preserved.

Production deployment and rollback must be validated
separately before final Azure acceptance.

No production deployment is required to execute the CI tests.

## Current limitations

The frontend is currently a minimal public PWA shell.

Authenticated business screens, client-side authentication,
logout cache cleanup and advanced SPA navigation require
additional application integration.

Offline access is limited to public static resources.
API operations require network connectivity.

## Windows DEV deployment

The Windows deployment scripts support API and PWA WARs.

The CI deployment implementation includes:

- Successful main-branch workflow verification.
- Approved source commit verification.
- Independent API and PWA attestations.
- PWA resource verification against approved Git objects.
- SHA-256 verification of artifacts and backups.
- WildFly managed content hash comparison.
- Localhost-only deployment restrictions.
- Virtual host alias preflight validation.
- Previous application health verification.
- Restoration of both WAR deployments on failure.
- Conditional removal of a failed first PWA deployment.
- Legacy virtual host migration and restoration.
- TLS 1.3 health checks.

### Existing DEV installations

Prepare the candidate host using prepare-pwa-migration.cli
before attempting the first WAR migration.

The legacy static directory must remain available
until successful migration and rollback acceptance.

### Validation status

Windows deployment and migration implementation is
prepared but requires functional testing on Windows.

The WildFly CLI output parsing, first migration,
normal update and simulated failure rollback must
be verified before operational acceptance.

The SHA-1 managed content identifier is used only
for matching WildFly deployment content.
Artifact authentication relies on attestations
and SHA-256 integrity checks.

Database migration rollback is outside this mechanism.
