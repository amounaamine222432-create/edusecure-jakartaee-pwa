# Local Docker Deployment

This deployment builds the API with Java 25, runs the WAR on WildFly 42 with a
Java 25 runtime, serves the PWA through Nginx, and stores IAM data in
PostgreSQL. Nginx forwards `/api` requests to WildFly.

## Required configuration

Set these variables in the shell before starting the stack:

- `EDUSECURE_DB_PASSWORD`: PostgreSQL password.
- `EDUSECURE_POSTGRES_ADMIN_PASSWORD`: password for the PostgreSQL
  administrative account used only by the database container.
- `EDUSECURE_BOOTSTRAP_ADMIN_EMAIL`: initial administrator email.
- `EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD`: initial administrator password
  (12-128 characters).
- `EDUSECURE_PASETO_PRIVATE_KEY`: base64-encoded Ed25519 PKCS#8 private key.
- `EDUSECURE_PASETO_PUBLIC_KEY`: base64-encoded Ed25519 X.509 public key.

Generate and store the Ed25519 key pair outside the repository. The public and
private keys must belong to the same pair; protect the private key as a
production secret. The signing key must remain stable across API restarts.
The private key must be PKCS#8 DER and the public key X.509 DER; base64-encode
each DER file without line breaks for the corresponding environment variable.
For example, OpenSSL can export an Ed25519 PEM key pair to those DER formats
with `openssl pkcs8` and `openssl pkey -pubout`.

## Run tests in Docker

Run the full Maven verification suite in an isolated Java 25 container. This
does not start the application stack or require the database and IAM secrets:

```bash
docker compose -f deployment/docker/compose.test.yaml run --build --rm tests
```

The API image build also runs `mvn clean verify` before packaging the WAR.

## Start the stack

From the repository root:

```bash
docker compose -f deployment/docker/compose.yaml up --build -d
```

Open <http://localhost:8080>. Check the health endpoint with:

```bash
curl --fail http://localhost:8080/api/health
```

Stop the containers with:

```bash
docker compose -f deployment/docker/compose.yaml down
```

PostgreSQL data is kept in the `edusecure-postgres-data` volume. Use
`docker compose ... down -v` only when intentionally deleting that data.

## IAM API

- `POST /api/iam/register` creates a `STUDENT` account.
- `POST /api/iam/login` returns a short-lived PASETO v4.public bearer token.
- `GET` and `PATCH /api/iam/me` read and update the current profile.
- `PATCH /api/iam/me/password` changes the current user's password.
- `GET /api/iam/users`, `GET /api/iam/users/{id}`, and the user role/status
  endpoints require `ADMIN`.
- Role listing, creation, and deletion require `ADMIN`.

Use the returned token as `Authorization: Bearer <token>`. Built-in roles are
`ADMIN`, `ISSUER`, `TEACHER`, and `STUDENT`; public registration cannot assign
privileged roles. The configured bootstrap account receives `ADMIN` only when
it is first created.
Custom role names can be assigned, but do not grant endpoint access unless an
endpoint's `@RolesAllowed` policy is updated as well.

Access tokens expire after 15 minutes. Passwords are stored using Argon2id.
PKCE support uses the standard S256 method; SHA3-224 is available separately
and is not substituted for the PKCE challenge.

To expose a different local HTTP port, set `EDUSECURE_PORT` before starting
Compose. This development deployment uses HTTP; production must terminate TLS
and protect all configured secrets.
