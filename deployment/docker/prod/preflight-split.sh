#!/usr/bin/env bash
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/edusecure-prod}"

: "${API_IMAGE:?missing API_IMAGE}"
: "${IAM_IMAGE:?missing IAM_IMAGE}"
: "${WEB_IMAGE:?missing WEB_IMAGE}"

for image in "$API_IMAGE" "$IAM_IMAGE" "$WEB_IMAGE"; do

    if ! [[ "$image" =~ ^ghcr\.io/[a-z0-9._/-]+@sha256:[0-9a-f]{64}$ ]]; then
        echo "Invalid immutable image reference" >&2
        exit 2
    fi

done

echo "THREE_IMMUTABLE_IMAGE_REFERENCES_PASS"

for service in api iam; do

    ENV_FILE="$APP_DIR/secrets/$service/$service-elytron.env"
    STORE="$APP_DIR/secrets/$service/edusecure.cs"
    MASTER="$APP_DIR/secrets/$service/edusecure-cs-password"

    for file in "$ENV_FILE" "$STORE" "$MASTER"; do

        test -f "$file"
        test -s "$file"
        test ! -L "$file"

        mode=$(stat -c '%a' "$file")

        if [[ "$mode" != 600 && "$mode" != 400 ]]; then
            echo "Invalid credential permissions" >&2
            exit 4
        fi

    done

    for file in "$STORE" "$MASTER"; do
        test "$(stat -c '%u' "$file")" = 1000
    done

    if grep -Eq '^(EDUSECURE_DB_PASSWORD|EDUSECURE_AUDIT_DB_PASSWORD|EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD|EDUSECURE_PASETO_PRIVATE_KEY|EDUSECURE_AUDIT_KEY|EDUSECURE_CS_PASSWORD|EDUSECURE_IAM_SERVICE_TOKEN|EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD)=' "$ENV_FILE"; then
        echo "Plaintext secret configuration forbidden" >&2
        exit 4
    fi

    echo "INDEPENDENT_SECRET_FILES_PASS: $service"

done

require_different_files() {

    local first="$1"
    local second="$2"
    local result=0

    cmp -s "$first" "$second" || result=$?

    case "$result" in
        0)
            echo "Credential files must be independent" >&2
            exit 4
            ;;
        1)
            return 0
            ;;
        *)
            echo "Credential comparison unavailable" >&2
            exit 4
            ;;
    esac
}

require_different_files \
    "$APP_DIR/secrets/api/edusecure.cs" \
    "$APP_DIR/secrets/iam/edusecure.cs"

require_different_files \
    "$APP_DIR/secrets/api/edusecure-cs-password" \
    "$APP_DIR/secrets/iam/edusecure-cs-password"

echo "CREDENTIAL_STORE_SEPARATION_PASS"

test -s "$APP_DIR/tls/iam-ca.pem"
test -s "$APP_DIR/tls/iam.p12"

test ! -L "$APP_DIR/tls/iam-ca.pem"
test ! -L "$APP_DIR/tls/iam.p12"

test "$(stat -c '%u' "$APP_DIR/tls/iam.p12")" = 1000

mode=$(stat -c '%a' "$APP_DIR/tls/iam.p12")

[[ "$mode" == 600 || "$mode" == 400 ]]

openssl x509 \
    -in "$APP_DIR/tls/iam-ca.pem" \
    -noout \
    -checkend 86400

grep -qx 'EDUSECURE_STORAGE=postgres' \
    "$APP_DIR/secrets/api/api-elytron.env"

echo "SPLIT_PRODUCTION_PREFLIGHT_PASS"
