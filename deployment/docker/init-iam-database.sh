#!/bin/sh
set -eu

psql \
    --username "$POSTGRES_USER" \
    --dbname "$POSTGRES_DB" \
    --set=app_password="$EDUSECURE_DB_PASSWORD" \
    --set=app_database="$POSTGRES_DB" \
    --set=ON_ERROR_STOP=1 <<'SQL'
CREATE ROLE edusecure LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE :"app_database" TO edusecure;
ALTER ROLE edusecure
    NOSUPERUSER NOCREATEDB NOCREATEROLE
    NOREPLICATION NOBYPASSRLS;

REVOKE CREATE ON SCHEMA public FROM PUBLIC, edusecure;

REVOKE CREATE, TEMPORARY
    ON DATABASE :"app_database" FROM PUBLIC, edusecure;
SQL

# Initialize IAM objects using the migration administrator.
psql \
    --username "$POSTGRES_USER" \
    --dbname "$POSTGRES_DB" \
    --set=ON_ERROR_STOP=1 \
    --file=/opt/edusecure-migrations/iam-schema.sql
