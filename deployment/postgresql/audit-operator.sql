-- Execute as the database administrator.
-- The edusecure_auditor login role must already exist.
-- Password provisioning must happen outside this script.

BEGIN;

ALTER ROLE edusecure_auditor
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOREPLICATION
    NOBYPASSRLS
    NOINHERIT;

REVOKE ALL PRIVILEGES ON SCHEMA edusecure
    FROM edusecure_auditor;

REVOKE ALL PRIVILEGES ON ALL TABLES IN SCHEMA edusecure
    FROM edusecure_auditor;

REVOKE ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA edusecure
    FROM edusecure_auditor;

GRANT USAGE ON SCHEMA edusecure
    TO edusecure_auditor;

GRANT SELECT ON edusecure.audit_event
    TO edusecure_auditor;

ALTER ROLE edusecure_auditor
    SET default_transaction_read_only = on;

COMMIT;
