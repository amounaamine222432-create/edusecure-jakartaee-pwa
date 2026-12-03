-- Run as the migration administrator after schema.sql.
DO $$
BEGIN
    IF NOT has_table_privilege('edusecure_app','edusecure.audit_event','INSERT') OR
       NOT has_table_privilege('edusecure_app','edusecure.audit_event','SELECT') OR
       has_table_privilege('edusecure_app','edusecure.audit_event','UPDATE') OR
       has_table_privilege('edusecure_app','edusecure.audit_event','DELETE') OR
       has_table_privilege('edusecure_app','edusecure.audit_event','TRUNCATE') THEN
        RAISE EXCEPTION 'Unexpected audit table privileges';
    END IF;
END $$;
