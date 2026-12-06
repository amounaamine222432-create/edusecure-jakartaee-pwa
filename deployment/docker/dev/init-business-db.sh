#!/usr/bin/env bash

set -euo pipefail

test "${GITHUB_ACTIONS:-}" = true

: "${DEV_RUNTIME_DIRECTORY:?required}"

ROOT=$(cd "$(dirname "$0")/../../.." && pwd)

set -a
source "$DEV_RUNTIME_DIRECTORY/runtime.env"
set +a

COMPOSE=(
    docker compose
    --env-file "$DEV_RUNTIME_DIRECTORY/runtime.env"
    -p edusecure-split-dev
    -f "$ROOT/deployment/docker/dev/compose.yaml"
)

"${COMPOSE[@]}" exec -T db \
    psql \
        -U postgres \
        -d edusecure \
        -v ON_ERROR_STOP=1 \
        -v app_password="$DEV_AUDIT_DB_PASSWORD" \
        <<'SQL'
CREATE ROLE edusecure_app
    LOGIN PASSWORD :'app_password'
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOREPLICATION
    NOBYPASSRLS;

GRANT CONNECT ON DATABASE edusecure TO edusecure_app;

REVOKE CREATE ON SCHEMA public FROM edusecure_app;

REVOKE CREATE, TEMPORARY ON DATABASE edusecure
    FROM edusecure_app;
SQL

"${COMPOSE[@]}" exec -T db \
    psql \
        -U postgres \
        -d edusecure \
        -v ON_ERROR_STOP=1 \
        < "$ROOT/deployment/postgresql/schema.sql"

echo "DEV_BUSINESS_DATABASE_INITIALIZED"

"${COMPOSE[@]}" exec -T db \
    psql -U postgres -d edusecure \
    -v ON_ERROR_STOP=1 <<'SQL'
DO $$
BEGIN

    IF has_table_privilege(
        'edusecure_app',
        'edusecure_iam.iam_users',
        'SELECT'
    ) THEN
        RAISE EXCEPTION 'Business API can read IAM users';
    END IF;

    IF has_table_privilege(
        'edusecure',
        'edusecure.document',
        'SELECT'
    ) THEN
        RAISE EXCEPTION 'IAM can read business documents';
    END IF;

    IF has_table_privilege(
        'edusecure_app',
        'edusecure.audit_event',
        'DELETE'
    ) THEN
        RAISE EXCEPTION 'Business API can delete audit';
    END IF;

    IF NOT has_table_privilege(
        'edusecure_app',
        'edusecure.document',
        'INSERT'
    ) THEN
        RAISE EXCEPTION 'Business insert privilege missing';
    END IF;

END
$$;
SQL

echo "DEV_DATABASE_PRIVILEGE_ISOLATION_PASS"
