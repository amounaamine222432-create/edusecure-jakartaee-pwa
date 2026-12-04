#!/bin/sh
set -eu
for name in EDUSECURE_DB_URL EDUSECURE_DB_USER EDUSECURE_DB_PASSWORD \
            EDUSECURE_BOOTSTRAP_ADMIN_EMAIL EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD \
            EDUSECURE_PASETO_PRIVATE_KEY EDUSECURE_PASETO_PUBLIC_KEY \
            EDUSECURE_AUDIT_KEY EDUSECURE_AUDIT_JDBC_URL \
            EDUSECURE_AUDIT_DB_USER EDUSECURE_AUDIT_DB_PASSWORD; do
    eval 'value=${'"$name"'-}'
    if [ -z "$value" ]; then
        echo "Missing required production configuration: $name" >&2
        exit 2
    fi
done
if [ "${EDUSECURE_STORAGE:-}" != postgres ]; then
    echo 'Production requires EDUSECURE_STORAGE=postgres' >&2
    exit 2
fi
# Configure datasource at runtime. CLI stores env expressions, not actual passwords.
"${JBOSS_HOME}/bin/jboss-cli.sh" --file=/opt/jboss/provision-datasource.cli
exec /opt/jboss/api-entrypoint.sh
