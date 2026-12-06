-- Run as migration administrator after all schemas and roles exist.
BEGIN;

DO $$
DECLARE
    account text;
    tbl text;
    privilege text;
BEGIN

    -- 1. No administrative privileges.
    FOREACH account IN ARRAY ARRAY[
        'edusecure_app',
        'edusecure',
        'edusecure_auditor'
    ]
    LOOP
        IF NOT EXISTS (
            SELECT 1
            FROM pg_roles
            WHERE rolname = account
        ) THEN
            RAISE EXCEPTION 'Missing role: %', account;
        END IF;

        IF EXISTS (
            SELECT 1
            FROM pg_roles
            WHERE rolname = account
              AND (
                  rolsuper OR rolcreatedb OR rolcreaterole
                  OR rolreplication OR rolbypassrls
              )
        ) THEN
            RAISE EXCEPTION
                'Administrative privilege detected: %', account;
        END IF;

        IF has_database_privilege(
            account, current_database(), 'CREATE'
        ) OR has_database_privilege(
            account, current_database(), 'TEMP'
        ) THEN
            RAISE EXCEPTION
                'Unexpected database privileges: %', account;
        END IF;

        IF EXISTS (
            SELECT 1 FROM pg_namespace
            WHERE has_schema_privilege(
                account, oid, 'CREATE'
            )
        ) THEN
            RAISE EXCEPTION
                'Unexpected schema CREATE privilege: %', account;
        END IF;

        RAISE NOTICE 'PASS: runtime privileges for %', account;
    END LOOP;

    -- 2. API and auditor cannot access IAM tables.
    FOREACH account IN ARRAY ARRAY[
        'edusecure_app',
        'edusecure_auditor'
    ]
    LOOP
        IF has_schema_privilege(
            account, 'edusecure_iam', 'USAGE'
        ) THEN
            RAISE EXCEPTION
                'Unexpected IAM schema access: %', account;
        END IF;

        FOREACH tbl IN ARRAY ARRAY[
            'edusecure_iam.iam_users',
            'edusecure_iam.iam_roles',
            'edusecure_iam.iam_user_roles'
        ]
        LOOP
            FOREACH privilege IN ARRAY ARRAY[
                'SELECT', 'INSERT', 'UPDATE',
                'DELETE', 'TRUNCATE', 'REFERENCES', 'TRIGGER'
            ]
            LOOP
                IF has_table_privilege(account, tbl, privilege)
                THEN
                    RAISE EXCEPTION
                        'Forbidden access: % % %',
                        account, privilege, tbl;
                END IF;
            END LOOP;
        END LOOP;
    END LOOP;

    RAISE NOTICE 'PASS: API and auditor isolated from IAM';

    -- 3. IAM cannot access business data or audit.
    IF has_schema_privilege(
        'edusecure', 'edusecure', 'USAGE'
    ) THEN
        RAISE EXCEPTION 'IAM can access business schema';
    END IF;

    FOREACH tbl IN ARRAY ARRAY[
        'edusecure.document',
        'edusecure.audit_event'
    ]
    LOOP
        FOREACH privilege IN ARRAY ARRAY[
            'SELECT', 'INSERT', 'UPDATE',
            'DELETE', 'TRUNCATE', 'REFERENCES', 'TRIGGER'
        ]
        LOOP
            IF has_table_privilege('edusecure', tbl, privilege)
            THEN
                RAISE EXCEPTION
                    'Forbidden IAM access: % %',
                    privilege, tbl;
            END IF;
        END LOOP;
    END LOOP;

    RAISE NOTICE 'PASS: IAM isolated from business and audit';

    -- 4. API has exactly the required business privileges.
    FOREACH tbl IN ARRAY ARRAY[
        'edusecure.document',
        'edusecure.audit_event'
    ]
    LOOP
        FOREACH privilege IN ARRAY ARRAY['SELECT', 'INSERT']
        LOOP
            IF NOT has_table_privilege(
                'edusecure_app', tbl, privilege
            ) THEN
                RAISE EXCEPTION
                    'Missing API privilege: % %', privilege, tbl;
            END IF;
        END LOOP;

        FOREACH privilege IN ARRAY ARRAY[
            'UPDATE', 'DELETE', 'TRUNCATE',
            'REFERENCES', 'TRIGGER'
        ]
        LOOP
            IF has_table_privilege(
                'edusecure_app', tbl, privilege
            ) THEN
                RAISE EXCEPTION
                    'Excessive API privilege: % %', privilege, tbl;
            END IF;
        END LOOP;
    END LOOP;

    RAISE NOTICE 'PASS: API least privilege';

    -- 5. IAM permissions match the repository operations.
    FOREACH privilege IN ARRAY ARRAY[
        'SELECT', 'INSERT', 'UPDATE'
    ]
    LOOP
        IF NOT has_table_privilege(
            'edusecure',
            'edusecure_iam.iam_users',
            privilege
        ) THEN
            RAISE EXCEPTION 'Missing IAM users privilege';
        END IF;
    END LOOP;

    IF has_table_privilege(
        'edusecure', 'edusecure_iam.iam_users', 'DELETE'
    ) THEN
        RAISE EXCEPTION 'IAM user deletion privilege detected';
    END IF;

    FOREACH tbl IN ARRAY ARRAY[
        'edusecure_iam.iam_roles',
        'edusecure_iam.iam_user_roles'
    ]
    LOOP
        FOREACH privilege IN ARRAY ARRAY[
            'SELECT', 'INSERT', 'DELETE'
        ]
        LOOP
            IF NOT has_table_privilege(
                'edusecure', tbl, privilege
            ) THEN
                RAISE EXCEPTION
                    'Missing IAM privilege: % %', privilege, tbl;
            END IF;
        END LOOP;

        IF has_table_privilege('edusecure', tbl, 'UPDATE')
        THEN
            RAISE EXCEPTION 'Unexpected IAM UPDATE: %', tbl;
        END IF;
    END LOOP;

    FOREACH tbl IN ARRAY ARRAY[
        'edusecure_iam.iam_users',
        'edusecure_iam.iam_roles',
        'edusecure_iam.iam_user_roles'
    ]
    LOOP
        FOREACH privilege IN ARRAY ARRAY[
            'TRUNCATE', 'REFERENCES', 'TRIGGER'
        ]
        LOOP
            IF has_table_privilege('edusecure', tbl, privilege)
            THEN
                RAISE EXCEPTION
                    'Excessive IAM privilege: % %', privilege, tbl;
            END IF;
        END LOOP;
    END LOOP;

    RAISE NOTICE 'PASS: IAM least privilege';

    -- 6. Independent auditor is read-only.
    IF NOT has_table_privilege(
        'edusecure_auditor',
        'edusecure.audit_event',
        'SELECT'
    ) THEN
        RAISE EXCEPTION 'Missing auditor SELECT privilege';
    END IF;

    FOREACH privilege IN ARRAY ARRAY[
        'INSERT', 'UPDATE', 'DELETE',
        'TRUNCATE', 'REFERENCES', 'TRIGGER'
    ]
    LOOP
        IF has_table_privilege(
            'edusecure_auditor',
            'edusecure.audit_event',
            privilege
        ) THEN
            RAISE EXCEPTION
                'Forbidden auditor privilege: %', privilege;
        END IF;
    END LOOP;

    FOREACH privilege IN ARRAY ARRAY[
        'SELECT', 'INSERT', 'UPDATE', 'DELETE',
        'TRUNCATE', 'REFERENCES', 'TRIGGER'
    ]
    LOOP
        IF has_table_privilege(
            'edusecure_auditor',
            'edusecure.document',
            privilege
        ) THEN
            RAISE EXCEPTION
                'Forbidden auditor document access: %', privilege;
        END IF;
    END LOOP;

    RAISE NOTICE 'PASS: independent auditor read-only';

    -- 7. Runtime accounts must not own application tables.
    IF EXISTS (
        SELECT 1
        FROM pg_tables
        WHERE schemaname IN ('edusecure', 'edusecure_iam')
          AND tableowner IN (
              'edusecure_app',
              'edusecure',
              'edusecure_auditor'
          )
    ) THEN
        RAISE EXCEPTION 'Runtime account owns application tables';
    END IF;

    RAISE NOTICE 'PASS: independent table ownership';

    RAISE NOTICE 'POSTGRESQL_CROSS_SERVICE_ISOLATION_SUCCESS';

END $$;

ROLLBACK;
