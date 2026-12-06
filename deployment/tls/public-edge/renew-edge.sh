#!/bin/bash

set -Eeuo pipefail
umask 077

EDGE=/etc/edusecure-tls-edge-v2
CONTAINER=edusecure-tls-edge-v2

LINEAGE="${RENEWED_LINEAGE:-}"

case "$LINEAGE" in

    /etc/letsencrypt/live/edusecure.tech)
        NAME=main
        DOMAINS="edusecure.tech www.edusecure.tech"
        EXPECTED_STATUS=200
        ;;

    /etc/letsencrypt/live/edusecure-services)
        NAME=services
        DOMAINS="api.edusecure.tech iam.edusecure.tech"
        EXPECTED_STATUS=503
        ;;

    *)
        echo "UNRELATED_CERTIFICATE_SKIPPED"
        exit 0
        ;;

esac

GID=$(getent group edusecure-tls | cut -d: -f3)

test -n "$GID"
test "$GID" != 101
test "$GID" != 0

exec 9>/run/lock/edusecure-tls-edge-v2.lock

flock -x -w 60 9

CERT_DIR="$EDGE/certs/$NAME"

BACKUP=$(mktemp -d /root/edusecure-tls-renew.XXXXXX)

cp -p "$CERT_DIR/fullchain.pem" "$BACKUP/fullchain.pem"
cp -p "$CERT_DIR/privkey.pem" "$BACKUP/privkey.pem"

ACTIVATED=0
SUCCESS=0

cleanup() {

    STATUS=$?

    trap - EXIT
    set +e

    if [ "$SUCCESS" != 1 ] &&
       [ "$ACTIVATED" = 1 ]; then

        echo "RENEWAL_FAILED_RESTORING_CERTIFICATE"

        if cp -p "$BACKUP/fullchain.pem" "$CERT_DIR/fullchain.pem" &&
           cp -p "$BACKUP/privkey.pem" "$CERT_DIR/privkey.pem" &&
           docker exec "$CONTAINER" nginx -t -c /edge/nginx.conf &&
           docker exec "$CONTAINER" nginx -s reload -c /edge/nginx.conf
        then
            echo "RENEWAL_ROLLBACK_SUCCESS"
        else
            echo "RENEWAL_ROLLBACK_FAILED"
            echo "BACKUP_RETAINED=$BACKUP"
            exit 1
        fi

    fi

    rm -f "$CERT_DIR/fullchain.pem.next"
    rm -f "$CERT_DIR/privkey.pem.next"

    rm -rf "$BACKUP"

    exit "$STATUS"
}

trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

echo "=== VERIFY RENEWED CERTIFICATE ==="

openssl x509 \
    -in "$LINEAGE/fullchain.pem" \
    -noout -checkend 86400

openssl verify \
    -CApath /etc/ssl/certs \
    -untrusted "$LINEAGE/chain.pem" \
    "$LINEAGE/cert.pem"

for domain in $DOMAINS; do

    openssl verify \
        -CApath /etc/ssl/certs \
        -untrusted "$LINEAGE/chain.pem" \
        -verify_hostname "$domain" \
        "$LINEAGE/cert.pem"

done

CERT_HASH=$(openssl x509 \
    -in "$LINEAGE/fullchain.pem" \
    -pubkey -noout |
    openssl pkey -pubin -outform DER |
    sha256sum)

KEY_HASH=$(openssl pkey \
    -in "$LINEAGE/privkey.pem" \
    -pubout -outform DER |
    sha256sum)

test "$CERT_HASH" = "$KEY_HASH"

echo "RENEWED_CERTIFICATE_VALIDATED: $NAME"

install -m 0444 -o root -g root \
    "$LINEAGE/fullchain.pem" \
    "$CERT_DIR/fullchain.pem.next"

install -m 0440 -o root -g "$GID" \
    "$LINEAGE/privkey.pem" \
    "$CERT_DIR/privkey.pem.next"

ACTIVATED=1

mv -f "$CERT_DIR/fullchain.pem.next" \
    "$CERT_DIR/fullchain.pem"

mv -f "$CERT_DIR/privkey.pem.next" \
    "$CERT_DIR/privkey.pem"

docker exec "$CONTAINER" \
    nginx -t -c /edge/nginx.conf

docker exec "$CONTAINER" \
    nginx -s reload -c /edge/nginx.conf

EXPECTED=$(openssl x509 \
    -in "$LINEAGE/cert.pem" \
    -noout -fingerprint -sha256)

for domain in $DOMAINS; do

    READY=0

    for attempt in $(seq 1 10); do

        ACTUAL=$(timeout 10 openssl s_client \
            -connect 127.0.0.1:18490 \
            -servername "$domain" \
            -verify_hostname "$domain" \
            -verify_return_error \
            -CApath /etc/ssl/certs \
            -tls1_3 \
            </dev/null 2>/dev/null |
            openssl x509 \
                -noout -fingerprint -sha256 \
                2>/dev/null || true)

        STATUS=$(curl -sS \
            --noproxy '*' \
            --resolve "$domain:18490:127.0.0.1" \
            -H "Host: $domain" \
            --tlsv1.3 --tls-max 1.3 \
            --max-time 5 \
            -o "$BACKUP/response" \
            -w '%{http_code}' \
            "https://$domain:18490/api/health" \
            2>/dev/null || true)

        if [ "$ACTUAL" = "$EXPECTED" ] &&
           [ "$STATUS" = "$EXPECTED_STATUS" ]; then

            if [ "$NAME" = main ]; then
                grep -q '"status":"UP"' \
                    "$BACKUP/response" || continue
            fi

            READY=1
            break

        fi

        sleep 1

    done

    test "$READY" = 1

    echo "RENEWAL_TLS_HEALTH_PASS: $domain"

done

test "$(stat -c '%a' "$CERT_DIR/privkey.pem")" = 440
test "$(stat -c '%g' "$CERT_DIR/privkey.pem")" = "$GID"

SUCCESS=1

logger -t edusecure-tls-v2 \
    "Certificate synchronization successful: $NAME"

echo "TLS_EDGE_V2_RENEWAL_SUCCESS: $NAME"
