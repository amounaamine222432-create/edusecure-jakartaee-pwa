# EduSecure public TLS Edge

This directory contains sanitized configuration and renewal
scripts exported from the validated Azure TLS Edge v2.

## Files

- nginx.conf: validated TLS Edge v2 configuration.
- renew-edge.sh: certificate synchronization and rollback.
- certbot-deploy-hook.sh: Certbot hook wrapper.
- frpc-routing.example.toml: public routing blocks without
  authentication credentials.

These files are reference deployment components, not a
standalone automated production installer.

## Runtime prerequisites

- Nginx unprivileged container.
- Dedicated TLS group.
- Root-managed certificate directories.
- Certbot HTTP-01 Webroot validation.
- Docker host networking with loopback listeners.
- Existing FRPS and authenticated dedicated FRPC.
- Production operator authorization.

The current Azure deployment uses:

    Container: edusecure-tls-edge-v2
    Configuration: /etc/edusecure-tls-edge-v2
    HTTPS listener: 127.0.0.1:18490
    HTTP ACME listener: 127.0.0.1:18082

The group ID and paths are deployment-specific.

## Renewal installation

Reference destination paths:

    /etc/edusecure-tls-edge-v2/renew-edge.sh
    /etc/letsencrypt/renewal-hooks/deploy/91-edusecure-tls-edge-v2

Do not install or replace these scripts without operator
authorization and verification of the active runtime.

The current renewal health checks intentionally expect
HTTP 503 from the reserved API and IAM domains.

Update this policy during the authorized application cutover.

## Secret management

Never commit:

- Private keys.
- FRPC authentication tokens.
- Certbot account credentials.
- Complete production secret configurations.
- Root-only rollback backups.

See docs/security/PUBLIC-DOMAINS-TLS.md for the validation
results, architecture and remaining limitations.
