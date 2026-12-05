#!/bin/sh
set -eu

# Non-confidential production configuration.
for name in EDUSECURE_DB_URL EDUSECURE_DB_USER \
            EDUSECURE_BOOTSTRAP_ADMIN_EMAIL \
            EDUSECURE_PASETO_PUBLIC_KEY \
            EDUSECURE_AUDIT_JDBC_URL \
            EDUSECURE_AUDIT_DB_USER; do
    eval 'value=${'"$name"'-}'
    if [ -z "$value" ]; then
        echo "Missing required production configuration: $name" >&2
        exit 2
    fi
done

if [ "${EDUSECURE_STORAGE:-}" != postgres ]; then
    echo "Production requires PostgreSQL storage" >&2
    exit 2
fi

if [ "${EDUSECURE_SECRET_MODE:-}" != elytron ]; then
    echo "Production requires Elytron secret mode" >&2
    exit 2
fi

# Reject legacy plaintext application secrets.
for name in EDUSECURE_DB_PASSWORD \
            EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD \
            EDUSECURE_PASETO_PRIVATE_KEY \
            EDUSECURE_AUDIT_KEY \
            EDUSECURE_AUDIT_DB_PASSWORD; do
    eval 'present=${'"$name"'+yes}'
    if [ "$present" = yes ]; then
        echo "Forbidden plaintext secret configuration: $name" >&2
        exit 2
    fi
done

STORE_FILE=/run/secrets/edusecure.cs
MASTER_FILE=/run/secrets/edusecure-cs-password

for file in "$STORE_FILE" "$MASTER_FILE"; do
    if [ ! -f "$file" ] || [ ! -s "$file" ] || [ ! -r "$file" ]; then
        echo "Required credential file unavailable: $file" >&2
        exit 2
    fi
done

# Reject plaintext master password injection.
if [ "${EDUSECURE_CS_PASSWORD+x}" = x ]; then
    echo "Forbidden plaintext master password configuration" >&2
    exit 2
fi

# Elytron retrieves the master password through COMMAND.
# Never export the master password into the process environment.

# Initialize the credential store before its dependent datasource.
"${JBOSS_HOME}/bin/jboss-cli.sh" \
    --file=/opt/jboss/provision-credential-store.cli

"${JBOSS_HOME}/bin/jboss-cli.sh" \
    --file=/opt/jboss/provision-datasource.cli

exec /opt/jboss/api-entrypoint.sh
