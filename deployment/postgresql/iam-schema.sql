-- Fresh database initialization.
-- Execute as migration administrator, never as IAM runtime.
BEGIN;

CREATE SCHEMA edusecure_iam;

REVOKE ALL ON SCHEMA edusecure_iam FROM PUBLIC;

CREATE TABLE edusecure_iam.iam_users (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL UNIQUE,
    display_name VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE edusecure_iam.iam_roles (
    name VARCHAR(32) PRIMARY KEY,
    description VARCHAR(200) NOT NULL
);

CREATE TABLE edusecure_iam.iam_user_roles (
    user_id UUID NOT NULL
        REFERENCES edusecure_iam.iam_users(id)
        ON DELETE CASCADE,
    role_name VARCHAR(32) NOT NULL
        REFERENCES edusecure_iam.iam_roles(name)
        ON DELETE RESTRICT,
    PRIMARY KEY (user_id, role_name)
);

CREATE UNIQUE INDEX iam_users_email_lower_unique
    ON edusecure_iam.iam_users (lower(email));

INSERT INTO edusecure_iam.iam_roles (name, description)
VALUES
    ('ADMIN', 'ADMIN role'),
    ('ISSUER', 'ISSUER role'),
    ('TEACHER', 'TEACHER role'),
    ('STUDENT', 'STUDENT role');

REVOKE ALL ON ALL TABLES IN SCHEMA edusecure_iam
    FROM PUBLIC, edusecure;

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

REVOKE CREATE ON SCHEMA edusecure_iam
    FROM edusecure;

REVOKE CREATE ON SCHEMA public
    FROM PUBLIC, edusecure;

COMMIT;
