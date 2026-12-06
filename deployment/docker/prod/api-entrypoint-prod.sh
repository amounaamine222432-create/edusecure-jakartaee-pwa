#!/bin/sh
set -eu

. /opt/jboss/require-prod-profile.sh

# Non-confidential production configuration.
for name in EDUSECURE_PASETO_PUBLIC_KEY \
            EDUSECURE_AUDIT_JDBC_URL \
            EDUSECURE_AUDIT_DB_USER \
            EDUSECURE_IAM_INTERNAL_URL; do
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
            EDUSECURE_AUDIT_DB_PASSWORD \
            EDUSECURE_IAM_SERVICE_TOKEN \
            CI_AUDITOR_DB_PASSWORD; do
    eval 'present=${'"$name"'+yes}'
    if [ "$present" = yes ]; then
        echo "Forbidden plaintext secret configuration: $name" >&2
        exit 2
    fi
done

# IAM configuration must not be injected into the business API.
for name in EDUSECURE_DB_URL EDUSECURE_DB_USER \
            EDUSECURE_BOOTSTRAP_ADMIN_EMAIL; do
    eval 'present=${'"$name"'+yes}'
    if [ "$present" = yes ]; then
        echo "Forbidden IAM configuration: $name" >&2
        exit 2
    fi
done

if [ "${EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD+x}" = x ]; then
    echo "Forbidden plaintext TLS credential" >&2
    exit 2
fi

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

if [ ! -s /run/tls/iam-ca.pem ] || [ ! -r /run/tls/iam-ca.pem ]; then
    echo "IAM CA certificate unavailable" >&2
    exit 2
fi

exec "${JBOSS_HOME}/bin/standalone.sh" \
    -b 0.0.0.0 \
    -P "$PROD_PROPERTIES"
