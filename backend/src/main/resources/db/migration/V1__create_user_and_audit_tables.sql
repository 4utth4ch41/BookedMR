-- Table Users
CREATE TABLE users (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    email VARCHAR(254) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255),

    role VARCHAR(20) NOT NULL DEFAULT 'EMPLOYEE',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING_ACTIVATION',

    activated_at TIMESTAMPTZ,
    password_changed_at TIMESTAMPTZ,
    status_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    status_changed_by BIGINT,
    created_by BIGINT,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_users_role
        CHECK (role IN ('EMPLOYEE', 'ADMIN')),

    CONSTRAINT ck_users_status
        CHECK (status IN (
            'PENDING_ACTIVATION',
            'ACTIVE',
            'SUSPENDED',
            'INACTIVE'
        )),

    CONSTRAINT ck_users_email
        CHECK (email <> '' AND email = BTRIM(email)),

    CONSTRAINT ck_users_first_name
        CHECK (BTRIM(first_name) <> ''),

    CONSTRAINT ck_users_last_name
        CHECK (BTRIM(last_name) <> ''),

    CONSTRAINT ck_users_active_credentials
        CHECK (
            status NOT IN ('ACTIVE', 'SUSPENDED')
            OR (
                password_hash IS NOT NULL
                AND activated_at IS NOT NULL
            )
        ),

    CONSTRAINT fk_users_created_by
        FOREIGN KEY (created_by)
        REFERENCES users(id),

    CONSTRAINT fk_users_status_changed_by
        FOREIGN KEY (status_changed_by)
        REFERENCES users(id)
);

CREATE UNIQUE INDEX uq_users_email
    ON users (LOWER(email));


-- Table user login
CREATE TABLE user_login_security (
    user_id BIGINT PRIMARY KEY,

    failed_attempts INTEGER NOT NULL DEFAULT 0,

    last_failed_at TIMESTAMPTZ,
    locked_at TIMESTAMPTZ,
    last_unlocked_at TIMESTAMPTZ,
    last_unlocked_by BIGINT,

    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_login_security_user
        FOREIGN KEY (user_id)
        REFERENCES users(id),

    CONSTRAINT fk_login_security_unlocked_by
        FOREIGN KEY (last_unlocked_by)
        REFERENCES users(id),

    CONSTRAINT ck_login_security_failed_attempts
        CHECK (failed_attempts BETWEEN 0 AND 5),

    CONSTRAINT ck_login_security_lock_state
        CHECK (
            (failed_attempts = 5 AND locked_at IS NOT NULL)
            OR
            (failed_attempts < 5 AND locked_at IS NULL)
        )
);

-- Audit log
CREATE TABLE audit_logs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    actor_user_id BIGINT,

    module VARCHAR(10) NOT NULL,
    event_type VARCHAR(80) NOT NULL,

    entity_type VARCHAR(50),
    entity_id VARCHAR(100),

    outcome VARCHAR(20) NOT NULL,

    metadata JSONB,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_audit_logs_actor
        FOREIGN KEY (actor_user_id)
        REFERENCES users(id),

    CONSTRAINT ck_audit_logs_module
        CHECK (module IN (
            'M01', 'M02', 'M03', 'M04',
            'M05', 'M06', 'M07', 'M08',
            'SYSTEM'
        )),

    CONSTRAINT ck_audit_logs_outcome
        CHECK (outcome IN (
            'SUCCESS',
            'FAILURE',
            'DENIED'
        ))
);

CREATE INDEX idx_audit_logs_actor_created
    ON audit_logs (actor_user_id, created_at DESC);

CREATE INDEX idx_audit_logs_event_created
    ON audit_logs (event_type, created_at DESC);

CREATE INDEX idx_audit_logs_created_at
    ON audit_logs (created_at);