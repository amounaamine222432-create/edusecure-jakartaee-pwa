#!/usr/bin/env bash
set -euo pipefail

test "${GITHUB_ACTIONS:-}" = true
: "${PROD_RUNTIME_ENV_FILE:?required}"

COMPOSE=(
    docker compose
    --env-file "$PROD_RUNTIME_ENV_FILE"
    -p edusecure-prod-runtime-ci
    -f deployment/docker/compose.prod-runtime-ci.yaml
)

for service in api iam; do

    "${COMPOSE[@]}" exec -T "$service" sh -ec '
        test ! -w /opt/edusecure/profiles/edusecure-prod.properties
        test ! -w /opt/edusecure/profiles/prod.sha256
        sha256sum -c /opt/edusecure/profiles/prod.sha256
    '

    for setting in \
        edusecure.environment=prod \
        edusecure.storage=postgres \
        edusecure.secret.mode=elytron \
        edusecure.tls.protocol=TLSv1.3 \
        edusecure.iam.internal.url=https://iam:8443/api/internal/identity \
        edusecure.pwa.cache.policy=static-only
    do

        key="${setting%%=*}"
        expected="${setting#*=}"

        command=':resolve-expression(expression="${'"$key"'}")'

        output=$(
            "${COMPOSE[@]}" exec -T "$service" \
                /opt/jboss/wildfly/bin/jboss-cli.sh \
                --connect \
                --command="$command"
        )

        grep -Fq '"outcome" => "success"' <<< "$output"

        grep -Fq "\"result\" => \"$expected\"" <<< "$output"

        echo "WILDFLY_PROPERTY_PASS: $service/$key"

    done

done

echo "WILDFLY_PRODUCTION_PROFILES_PASS: 12/12"
