# EduSecure - Public Domain Migration

## Target domain

- Application: https://edusecure.tech
- Alias: https://www.edusecure.tech
- API: https://edusecure.tech/api
- Health: https://edusecure.tech/api/health

## DNS

- A: edusecure.tech -> 172.189.57.109
- CNAME: www.edusecure.tech -> edusecure.tech
- TTL: 300 seconds

DNS resolution has been verified on 2026-12-05.
Azure public IP ownership must be reconfirmed before deployment.

## Deployment requirements

- Preserve the existing x4yd.tech services.
- Preserve the existing SSH administration endpoint.
- Configure the public reverse proxy for the new domain.
- Generate a trusted Let's Encrypt certificate.
- Configure HTTP to HTTPS redirection.
- Preserve TLS 1.2 and TLS 1.3.
- Disable obsolete TLS protocols.
- Configure automatic certificate renewal.
- Verify HTTPS, API health and SSL Labs.

## Status

DNS: configured and verified.
Public TLS: pending.
Production deployment: pending authorization.

The public-domain.env.example file is a configuration reference.
It is not automatically loaded by Docker Compose.

No Azure infrastructure changes have been performed.
