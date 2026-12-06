\set ON_ERROR_STOP on

BEGIN;

SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';

SELECT pg_advisory_xact_lock(1162105683, 1);

DO $$
BEGIN

    IF current_user = 'edusecure' THEN
        RAISE EXCEPTION
            'Migration requires an authorized database administrator';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM pg_namespace
        WHERE nspname = 'edusecure_iam'
    ) THEN
        RAISE EXCEPTION
            'Target IAM schema already exists';
    END IF;

    IF to_regclass('public.iam_users') IS NULL
        OR to_regclass('public.iam_roles') IS NULL
        OR to_regclass('public.iam_user_roles') IS NULL
    THEN
        RAISE EXCEPTION
            'Legacy IAM schema is incomplete';
    END IF;

END
$$;

LOCK TABLE
    public.iam_users,
    public.iam_roles,
    public.iam_user_roles
IN ACCESS EXCLUSIVE MODE;

CREATE TEMP TABLE migration_iam_counts
ON COMMIT DROP AS
SELECT
    (SELECT count(*) FROM public.iam_users) AS users_count,
    (SELECT count(*) FROM public.iam_roles) AS roles_count,
    (SELECT count(*) FROM public.iam_user_roles) AS mappings_count;

CREATE SCHEMA edusecure_iam;

REVOKE ALL ON SCHEMA edusecure_iam FROM PUBLIC;

ALTER TABLE public.iam_users
    SET SCHEMA edusecure_iam;

ALTER TABLE public.iam_roles
    SET SCHEMA edusecure_iam;

ALTER TABLE public.iam_user_roles
    SET SCHEMA edusecure_iam;

ALTER TABLE edusecure_iam.iam_users
    OWNER TO CURRENT_USER;

ALTER TABLE edusecure_iam.iam_roles
    OWNER TO CURRENT_USER;

ALTER TABLE edusecure_iam.iam_user_roles
    OWNER TO CURRENT_USER;

REVOKE ALL ON ALL TABLES
    IN SCHEMA edusecure_iam
    FROM PUBLIC, edusecure;

REVOKE ALL ON SCHEMA edusecure_iam
    FROM edusecure;

GRANT USAGE ON SCHEMA edusecure_iam
    TO edusecure;

GRANT SELECT, INSERT, UPDATE
    ON edusecure_iam.iam_users
    TO edusecure;

GRANT SELECT, INSERT, DELETE
    ON edusecure_iam.iam_roles
    TO edusecure;

GRANT SELECT, INSERT, DELETE
    ON edusecure_iam.iam_user_roles
    TO edusecure;

REVOKE CREATE ON SCHEMA public
    FROM PUBLIC, edusecure;

DO $$
DECLARE
    previous_counts record;
BEGIN

    SELECT *
    INTO previous_counts
    FROM migration_iam_counts;

    IF previous_counts.users_count <>
        (SELECT count(*) FROM edusecure_iam.iam_users)
    THEN
        RAISE EXCEPTION 'IAM user count mismatch';
    END IF;

    IF previous_counts.roles_count <>
        (SELECT count(*) FROM edusecure_iam.iam_roles)
    THEN
        RAISE EXCEPTION 'IAM role count mismatch';
    END IF;

    IF previous_counts.mappings_count <>
        (SELECT count(*) FROM edusecure_iam.iam_user_roles)
    THEN
        RAISE EXCEPTION 'IAM mapping count mismatch';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM edusecure_iam.iam_users u
        JOIN edusecure_iam.iam_user_roles r
            ON r.user_id = u.id
        WHERE u.active = TRUE
          AND r.role_name = 'ADMIN'
    ) THEN
        RAISE EXCEPTION
            'Migration requires at least one active administrator';
    END IF;

    IF has_table_privilege(
        'edusecure',
        'edusecure_iam.iam_user_roles',
        'UPDATE'
    ) THEN
        RAISE EXCEPTION
            'Unexpected IAM role UPDATE privilege';
    END IF;

    RAISE NOTICE 'IAM_MIGRATION_COUNTS_PASS';
    RAISE NOTICE 'IAM_MIGRATION_ADMIN_INVARIANT_PASS';

END
$$;

COMMIT;

\echo IAM_SCHEMA_MIGRATION_SUCCESS
