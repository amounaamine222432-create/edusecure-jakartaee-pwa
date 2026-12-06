# Public Domains and TLS Security

## Validation status

Date: 2026-12-06

Phase 10 operational validation completed on the Azure VM.
The split application runtime is not deployed yet.

## Public domains

| Domain | HTTPS status at /api/health |
| --- | --- |
| edusecure.tech | 200 - UP |
| www.edusecure.tech | 200 - UP |
| api.edusecure.tech | 503 - Reserved |
| iam.edusecure.tech | 503 - Reserved |

API and IAM deliberately remain unavailable until the
authorized split production deployment.

## DNS

- Cloudflare authoritative DNS.
- DNS-only public records.
- CAA permits Let's Encrypt.
- Both new A records validated against two authoritative
  servers and two public recursive resolvers.

## Public architecture

Internet -> Cloudflare DNS -> Azure FRPS -> dedicated FRPC.

HTTPS routes to Nginx TLS Edge v2 on 127.0.0.1:18490.
HTTP routes to the ACME redirect service on 127.0.0.1:18082.

The historical application remains behind 127.0.0.1:18080.
The historical TLS edge remains on port 18444 for rollback.

## Certificates

Two independent Let's Encrypt ECDSA certificate lineages:

- edusecure.tech: root and www, expires 2027-03-05.
- edusecure-services: API and IAM, expires 2027-03-06.

Certificate SANs, validity, public/private key matching
and trusted chains were verified.

Private keys are not stored in Git.

## TLS Edge v2 security

- TLS 1.3 exclusively.
- TLS 1.0, TLS 1.1 and TLS 1.2 rejected.
- HTTP/2 enabled.
- TLS early data disabled.
- TLS session tickets disabled.
- Unknown SNI rejected.
- SNI/Host mismatch rejected with HTTP 421.
- HSTS max-age=300.
- Dedicated TLS group, GID 988 on the current Azure VM.
- Private keys owned by root, mode 0440.
- Unprivileged container UID 101 and dedicated GID.
- Read-only root filesystem.
- All Linux capabilities dropped.
- No-new-privileges enabled.
- Loopback-only Nginx listener.
- Privacy-preserving access logging.
- Spoofable identity headers removed.
- API and IAM return HTTP 503 with no-store.

## Certificate renewal

Certbot uses HTTP-01 Webroot validation.

Webroot:
    /var/www/edusecure-acme

The TLS Edge v2 renewal script supports both lineages.

It verifies certificate validity, chain, hostnames and
private key correspondence before synchronizing files.

A lock prevents concurrent certificate synchronization.

Nginx configuration is tested before reload.
TLS fingerprints and HTTP health are checked after reload.
Certificate restoration is attempted if validation fails.

Both lineages were synchronized successfully.
The services lineage passed Certbot dry-run with deploy hooks.

The historical renewal hook remains installed during transition.

## Public security test results

| Test category | Passed |
| --- | ---: |
| TLS 1.3, HTTP/2 and trusted certificates | 4/4 |
| Legacy TLS protocol rejection | 12/12 |
| HSTS | 4/4 |
| Reserved API/IAM endpoint isolation | 16/16 |
| Cross-domain SNI/Host rejection | 12/12 |
| Public ACME challenge routing | 4/4 |
| TLS v2 private key permissions | 2/2 |
| Renewal configuration | 1/1 |
| Historical production health | 2/2 |
| Active container count | 1/1 |
| Total | 58/58 |

Observed validation markers:

- PHASE_10_2_PUBLIC_DNS_CONFIGURATION_SUCCESS
- PHASE_10_3_ACME_ROUTING_PATCH_SUCCESS
- PHASE_10_3_SERVICES_CERTIFICATE_SUCCESS
- PHASE_10_4_ISOLATED_TLS_CANDIDATE_SUCCESS
- PHASE_10_4_TLS_RENEWAL_HOOK_SUCCESS
- PHASE_10_4_PUBLIC_HTTPS_CUTOVER_SUCCESS
- PHASE_10_5_PUBLIC_TLS_ISOLATION_SUCCESS
- PHASE_10_6_LEGACY_KEY_HARDENING_SUCCESS
- PHASE_10_6_PUBLIC_ROLLBACK_SUCCESS

## Rollback validation

A controlled public routing rollback was executed:

1. Back up the active FRPC configuration.
2. Verify the historical and current configurations.
3. Route root and www HTTPS traffic to TLS Edge v1.
4. Verify historical production health.
5. Restore the TLS Edge v2 configuration.
6. Verify all four public domains and certificates.
7. Verify that all eight container identities are preserved.

Results:

- PUBLIC_ROLLBACK_TEST_PASS
- PUBLIC_V2_RECOVERY_TEST_PASS
- ALL_EIGHT_CONTAINERS_PRESERVED

HTTP ACME routing was preserved in both configurations.

The shared FRPS container and application containers
were not restarted during this rollback test.

## Historical key hardening

The previous group-readable key was changed to owner-only
mode 0400 with UID 101 and the dedicated TLS group.

The historical renewal script was adapted accordingly.

This is transitional hardening, not complete host UID isolation.

## Remaining limitations

- The new API and IAM application runtimes are not deployed.
- A real scheduled certificate renewal has not yet occurred.
- Renewal failure injection has not been tested.
- The historical TLS edge still uses host UID 101.
- Historical root-only backups contain sensitive material.
- HSTS duration is temporarily limited to 300 seconds.
- TLS terminates at the edge; the legacy upstream uses HTTP.
- The public routing rollback is not an application or
  PostgreSQL rollback.
- The renewal health policy must be adapted when API/IAM
  change from reserved HTTP 503 to active services.
- Automatic Azure production deployment remains disabled.

Application deployment is handled in Phase 11.
Application update and rollback are handled in Phase 12.
