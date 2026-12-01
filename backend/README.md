# Backend - Jakarta EE 11

The API includes PostgreSQL-backed identity and role management, Argon2id
password hashing, stateless PASETO v4.public bearer tokens, and PKCE S256
utilities. The local Docker setup and required IAM environment variables are
documented in [`deployment/docker/README.md`](../deployment/docker/README.md).

Public registration creates `STUDENT` accounts only. Privileged roles are
managed by an initial administrator account configured at startup.
