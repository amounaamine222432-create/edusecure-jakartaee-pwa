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
GRANT USAGE, CREATE ON SCHEMA public TO edusecure;
SQL
