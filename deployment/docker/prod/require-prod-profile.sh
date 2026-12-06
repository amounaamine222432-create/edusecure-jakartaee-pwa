#!/bin/sh
set -eu

PROD_PROPERTIES=/opt/edusecure/profiles/edusecure-prod.properties

if [ ! -f "$PROD_PROPERTIES" ] ||
   [ ! -r "$PROD_PROPERTIES" ] ||
   [ -w "$PROD_PROPERTIES" ] ||
   [ -L "$PROD_PROPERTIES" ]; then
    echo "Production profile unavailable or unsafe" >&2
    exit 2
fi

if ! sha256sum --check --status \
    /opt/edusecure/profiles/prod.sha256; then
    echo "Production profile integrity check failed" >&2
    exit 2
fi

test "${EDUSECURE_ENVIRONMENT-prod}" = prod
test "${EDUSECURE_SECRET_MODE-}" = elytron
test "${EDUSECURE_STORAGE-postgres}" = postgres

test "${EDUSECURE_IAM_INTERNAL_URL-https://iam:8443/api/internal/identity}" \
    = "https://iam:8443/api/internal/identity"

for setting in \
    'edusecure.environment=prod' \
    'edusecure.storage=postgres' \
    'edusecure.secret.mode=elytron' \
    'edusecure.tls.protocol=TLSv1.3' \
    'edusecure.iam.internal.url=https://iam:8443/api/internal/identity' \
    'edusecure.pwa.cache.policy=static-only'
do
    grep -Fxq "$setting" "$PROD_PROPERTIES"
done

readonly PROD_PROPERTIES

echo "PRODUCTION_PROFILE_INTEGRITY_PASS"
echo "PRODUCTION_PROFILE_POLICY_PASS"
