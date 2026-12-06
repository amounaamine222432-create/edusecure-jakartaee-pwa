#!/usr/bin/env bash
set -euo pipefail

test "${GITHUB_ACTIONS:-}" = true

LAB=$(mktemp -d)

trap 'rm -rf -- "$LAB"' EXIT

count=0

for image in \
    edusecure-prod-runtime-ci:test \
    edusecure-iam-runtime-ci:test
do

    docker image inspect "$image" >/dev/null

    expect_rejection() {

        local name="$1"
        shift

        local status=0

        timeout 30 docker run --rm \
            --network none \
            --memory=128m \
            --cpus=0.5 \
            -e EDUSECURE_SECRET_MODE=elytron \
            "$@" \
            --entrypoint /bin/sh \
            "$image" \
            -ec '
                . /opt/jboss/require-prod-profile.sh
                echo GUARD_UNEXPECTEDLY_ACCEPTED
            ' > "$LAB/result.log" 2>&1 || status=$?

        if [ "$status" != 1 ] && [ "$status" != 2 ]; then
            cat "$LAB/result.log"
            echo "Unexpected rejection status: $status" >&2
            exit 1
        fi

        if grep -q GUARD_UNEXPECTEDLY_ACCEPTED \
            "$LAB/result.log"; then

            echo "Unsafe configuration accepted" >&2
            exit 1

        fi

        count=$((count + 1))

        echo "PROD_PROFILE_REJECTION_PASS: $image/$name"
    }

    # Positive control: the original image must pass.
    docker run --rm \
        --network none \
        --memory=128m \
        -e EDUSECURE_SECRET_MODE=elytron \
        --entrypoint /bin/sh \
        "$image" \
        -ec '
            . /opt/jboss/require-prod-profile.sh
            echo GUARD_POSITIVE_CONTROL_PASS
        '

    expect_rejection dev-profile \
        -e EDUSECURE_ENVIRONMENT=dev

    expect_rejection plaintext-secrets \
        -e EDUSECURE_SECRET_MODE=env

    expect_rejection memory-storage \
        -e EDUSECURE_STORAGE=memory

    expect_rejection plaintext-iam \
        -e EDUSECURE_IAM_INTERNAL_URL=http://iam:8080/api/internal/identity

    expect_rejection missing-profile \
        --tmpfs /opt/edusecure/profiles

    rm -f -- "$LAB/tampered.properties"

    cp deployment/wildfly/prod/edusecure-prod.properties \
        "$LAB/tampered.properties"

    printf '\n# Unauthorized modification\n' \
        >> "$LAB/tampered.properties"

    chmod 444 "$LAB/tampered.properties"

    expect_rejection modified-profile \
        --mount "type=bind,source=$LAB/tampered.properties,target=/opt/edusecure/profiles/edusecure-prod.properties,readonly"

done

test "$count" = 12

echo "PROD_PROFILE_NEGATIVE_TESTS_PASS: 12/12"
