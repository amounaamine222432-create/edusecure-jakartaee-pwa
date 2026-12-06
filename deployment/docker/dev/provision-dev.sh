#!/usr/bin/env bash

set -euo pipefail
umask 077

ROOT=$(cd "$(dirname "$0")/../../.." && pwd)

if [ "$#" -ne 1 ]; then
    echo "Usage: provision-dev.sh NEW_DIRECTORY" >&2
    exit 2
fi

DIR="$1"

case "$DIR" in
    /tmp/edusecure-dev-*|"$HOME"/.edusecure-dev/*) ;;
    *)
        echo "Unsafe DEV runtime directory" >&2
        exit 2
        ;;
esac

test ! -e "$DIR"

mkdir -m 700 -- "$DIR"

export INTERNAL_TLS_DIRECTORY="$DIR/tls"

bash "$ROOT/tests/provision_ci_internal_tls.sh"

python3 - "$DIR" <<'PY'
from pathlib import Path
import base64
import secrets
import subprocess
import sys

root = Path(sys.argv[1])

def random_secret():
    return secrets.token_hex(32)

def write_env(name, values):

    p = root / name

    with p.open("x") as handle:

        for key, value in values.items():

            assert "\n" not in value
            assert "\r" not in value

            handle.write(f"{key}={value}\n")

    p.chmod(0o600)


admin_db = random_secret()
iam_db = random_secret()
audit_db = random_secret()
admin_password = random_secret()
audit_key = random_secret()
service_token = random_secret()

assert len({
    admin_db, iam_db, audit_db,
    admin_password, audit_key, service_token
}) == 6

private_der = subprocess.check_output([
    "openssl", "genpkey",
    "-algorithm", "ED25519",
    "-outform", "DER"
])

public_der = subprocess.check_output([
    "openssl", "pkey",
    "-inform", "DER",
    "-pubout", "-outform", "DER"
], input=private_der)

private_key = base64.b64encode(
    private_der
).decode()

public_key = base64.b64encode(
    public_der
).decode()

tls_password = (
    root / "tls/iam/keystore-password"
).read_text().strip()

assert len(tls_password) >= 32

api = {
    "EDUSECURE_PASETO_PUBLIC_KEY": public_key,
    "EDUSECURE_AUDIT_JDBC_URL":
        "jdbc:postgresql://db:5432/edusecure",
    "EDUSECURE_AUDIT_DB_USER":
        "edusecure_app",
    "EDUSECURE_AUDIT_DB_PASSWORD": audit_db,
    "EDUSECURE_AUDIT_KEY": audit_key,
    "EDUSECURE_IAM_SERVICE_TOKEN": service_token,
}

iam = {
    "EDUSECURE_DB_URL":
        "jdbc:postgresql://db:5432/edusecure",
    "EDUSECURE_DB_USER": "edusecure",
    "EDUSECURE_DB_PASSWORD": iam_db,
    "EDUSECURE_BOOTSTRAP_ADMIN_EMAIL":
        "admin@dev.edusecure.invalid",
    "EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD":
        admin_password,
    "EDUSECURE_PASETO_PRIVATE_KEY":
        private_key,
    "EDUSECURE_PASETO_PUBLIC_KEY":
        public_key,
    "EDUSECURE_IAM_SERVICE_TOKEN":
        service_token,
    "EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD":
        tls_password,
}

runtime = {
    "DEV_API_ENV_FILE":
        str(root / "api.env"),
    "DEV_IAM_ENV_FILE":
        str(root / "iam.env"),
    "DEV_TLS_DIRECTORY":
        str(root / "tls"),
    "DEV_POSTGRES_ADMIN_PASSWORD":
        admin_db,
    "DEV_IAM_DB_PASSWORD":
        iam_db,
    "DEV_AUDIT_DB_PASSWORD":
        audit_db,
    "DEV_WEB_PORT": "18090",
}

write_env("api.env", api)
write_env("iam.env", iam)
write_env("runtime.env", runtime)

# Remove the redundant standalone keystore password.
(root / "tls/iam/keystore-password").unlink()

print("DEV_RANDOM_SECRETS_GENERATED")
print("DEV_ED25519_KEY_PAIR_GENERATED")
print("DEV_API_ENVIRONMENT_READY")
print("DEV_IAM_ENVIRONMENT_READY")
print("DEV_RUNTIME_ENVIRONMENT_READY")
PY

echo "DEV_PROVISIONING_SUCCESS"
