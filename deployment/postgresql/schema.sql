-- Run once as a migration administrator, never as the application account.
-- The edusecure_app login must already exist and must not own these objects.
BEGIN;
CREATE SCHEMA edusecure;
REVOKE ALL ON SCHEMA edusecure FROM PUBLIC;
CREATE TABLE edusecure.document (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL,
    filename varchar(255) NOT NULL,
    sha256 varchar(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    size_bytes bigint NOT NULL CHECK (size_bytes BETWEEN 1 AND 10485760)
);
CREATE TABLE edusecure.audit_event (
    sequence bigint PRIMARY KEY CHECK (sequence > 0),
    event_time varchar(40) NOT NULL,
    actor varchar(64) NOT NULL CHECK (actor = 'anonymous' OR actor ~ '^[0-9a-f]{64}$'),
    action varchar(40) NOT NULL CHECK (action IN ('DOCUMENT_ISSUE','DOCUMENT_VERIFY','LOGIN','LOGOUT','ACCESS_DENIED','ROLE_CHANGE','RESOURCE_CHANGE')),
    resource_id uuid,
    outcome varchar(20) NOT NULL CHECK (outcome IN ('SUCCESS','FAILURE','DENIED','NOT_FOUND','INVALID')),
    previous_hash varchar(64) NOT NULL CHECK (previous_hash ~ '^[0-9a-f]{64}$'),
    event_hash varchar(64) NOT NULL CHECK (event_hash ~ '^[0-9a-f]{64}$')
);
REVOKE ALL ON ALL TABLES IN SCHEMA edusecure FROM PUBLIC, edusecure_app;
GRANT USAGE ON SCHEMA edusecure TO edusecure_app;
GRANT SELECT, INSERT ON edusecure.document, edusecure.audit_event TO edusecure_app;
COMMIT;
