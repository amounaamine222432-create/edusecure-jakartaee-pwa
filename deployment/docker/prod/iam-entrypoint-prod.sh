#!/bin/sh
set -eu

. /opt/jboss/require-prod-profile.sh

# Non-confidential production configuration.
for name in EDUSECURE_DB_URL \
            EDUSECURE_DB_USER \
            EDUSECURE_BOOTSTRAP_ADMIN_EMAIL \
            EDUSECURE_PASETO_PUBLIC_KEY; do
    eval 'value=${'"$name"'-}'
    if [ -z "$value" ]; then
        echo "Missing required production configuration: $name" >&2
        exit 2
    fi
done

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

# Business configuration must not be injected into IAM.
for name in EDUSECURE_AUDIT_JDBC_URL \
            EDUSECURE_AUDIT_DB_USER \
            EDUSECURE_IAM_INTERNAL_URL; do
    eval 'present=${'"$name"'+yes}'
    if [ "$present" = yes ]; then
        echo "Forbidden business configuration: $name" >&2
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

if [ ! -s /run/tls/iam.p12 ] || [ ! -r /run/tls/iam.p12 ]; then
    echo "IAM TLS keystore unavailable" >&2
    exit 2
fi

"${JBOSS_HOME}/bin/jboss-cli.sh" \
    --file=/opt/jboss/provision-iam-tls.cli

exec "${JBOSS_HOME}/bin/standalone.sh" \
    -b 0.0.0.0 \
    -P "$PROD_PROPERTIES"
