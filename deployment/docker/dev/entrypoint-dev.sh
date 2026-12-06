#!/bin/sh
set -eu

test "${EDUSECURE_ENVIRONMENT:-}" = dev
test "${EDUSECURE_SECRET_MODE:-}" = env
test "${EDUSECURE_STORAGE:-}" = postgres

PROFILE=/opt/edusecure/profiles/edusecure-dev.properties

test -r "$PROFILE"
test ! -w "$PROFILE"

grep -Fxq 'edusecure.environment=dev' "$PROFILE"
grep -Fxq 'edusecure.secret.mode=env' "$PROFILE"
grep -Fxq 'edusecure.storage=postgres' "$PROFILE"
grep -Fxq 'edusecure.tls.protocol=TLSv1.3' "$PROFILE"

for name in \
    EDUSECURE_PASETO_PUBLIC_KEY \
    EDUSECURE_IAM_SERVICE_TOKEN
do
    eval 'value=${'"$name"'-}'
    test -n "$value"
done

case "${EDUSECURE_SERVICE:-}" in

    api)

        for name in \
            EDUSECURE_AUDIT_JDBC_URL \
            EDUSECURE_AUDIT_DB_USER \
            EDUSECURE_AUDIT_DB_PASSWORD \
            EDUSECURE_AUDIT_KEY \
            EDUSECURE_IAM_INTERNAL_URL
        do
            eval 'value=${'"$name"'-}'
            test -n "$value"
        done

        for name in \
            EDUSECURE_PASETO_PRIVATE_KEY \
            EDUSECURE_DB_PASSWORD \
            EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD \
            EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD
        do
            eval 'present=${'"$name"'+yes}'
            test "$present" != yes
        done

        test -r /run/tls/iam-ca.pem

        test "$EDUSECURE_IAM_INTERNAL_URL" \
            = "https://iam:8443/api/internal/identity"

        "$JBOSS_HOME/bin/jboss-cli.sh" \
            --file=/opt/jboss/provision-datasource-dev.cli

        ;;

    iam)

        for name in \
            EDUSECURE_DB_URL \
            EDUSECURE_DB_USER \
            EDUSECURE_DB_PASSWORD \
            EDUSECURE_BOOTSTRAP_ADMIN_EMAIL \
            EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD \
            EDUSECURE_PASETO_PRIVATE_KEY \
            EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD
        do
            eval 'value=${'"$name"'-}'
            test -n "$value"
        done

        for name in \
            EDUSECURE_AUDIT_DB_PASSWORD \
            EDUSECURE_AUDIT_KEY \
            EDUSECURE_AUDIT_JDBC_URL \
            EDUSECURE_IAM_INTERNAL_URL
        do
            eval 'present=${'"$name"'+yes}'
            test "$present" != yes
        done

        test -r /run/tls/iam.p12

        "$JBOSS_HOME/bin/jboss-cli.sh" \
            --file=/opt/jboss/provision-iam-tls-dev.cli

        ;;

    *)

        echo "Unsupported DEV service" >&2
        exit 2

        ;;

esac

echo "DEV_PROFILE_READY: $EDUSECURE_SERVICE"

exec "$JBOSS_HOME/bin/standalone.sh" \
    -b 0.0.0.0 \
    -P "$PROFILE"
