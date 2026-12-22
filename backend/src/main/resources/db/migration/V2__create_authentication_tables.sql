
-- Account activation and invitation tokens
CREATE TABLE account_activation_tokens (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    purpose VARCHAR(30) NOT NULL,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,

    CONSTRAINT ck_activation_purpose CHECK (
        purpose IN ('INITIAL_INVITATION', 'RESEND_INVITATION')
    ),
    CONSTRAINT ck_activation_expiry CHECK (
        expires_at = created_at + INTERVAL '24 hours'
    ),
    CONSTRAINT ck_activation_terminal_state CHECK (
        used_at IS NULL OR revoked_at IS NULL
    )
);

CREATE UNIQUE INDEX uq_activation_outstanding
    ON account_activation_tokens(user_id)
    WHERE used_at IS NULL AND revoked_at IS NULL;

CREATE INDEX idx_activation_user_created
    ON account_activation_tokens(user_id, created_at DESC);


-- Password reset tokens
CREATE TABLE password_reset_tokens (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,

    CONSTRAINT ck_reset_expiry CHECK (
        expires_at = created_at + INTERVAL '30 minutes'
    ),
    CONSTRAINT ck_reset_terminal_state CHECK (
        used_at IS NULL OR revoked_at IS NULL
    )
);

CREATE UNIQUE INDEX uq_reset_outstanding
    ON password_reset_tokens(user_id)
    WHERE used_at IS NULL AND revoked_at IS NULL;

CREATE INDEX idx_reset_user_created
    ON password_reset_tokens(user_id, created_at DESC);


-- Authentication sessions
CREATE TABLE auth_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    last_activity_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    revocation_reason VARCHAR(50),

    CONSTRAINT ck_session_expiry CHECK (
        expires_at > created_at
        AND expires_at <= created_at + INTERVAL '8 hours'
    ),
    CONSTRAINT ck_session_revocation CHECK (
        (revoked_at IS NULL AND revocation_reason IS NULL)
        OR
        (revoked_at IS NOT NULL AND revocation_reason IS NOT NULL)
    )
);

CREATE INDEX idx_sessions_user
    ON auth_sessions(user_id);


-- Refresh token rotation
CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id UUID NOT NULL REFERENCES auth_sessions(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    replaced_by_id UUID,

    CONSTRAINT uq_refresh_session_id
        UNIQUE (session_id, id),

    CONSTRAINT fk_refresh_replacement
        FOREIGN KEY (session_id, replaced_by_id)
        REFERENCES refresh_tokens(session_id, id),

    CONSTRAINT ck_refresh_expiry CHECK (
        expires_at > created_at
        AND expires_at <= created_at + INTERVAL '8 hours'
    ),

    CONSTRAINT ck_refresh_replacement CHECK (
        replaced_by_id IS NULL
        OR (replaced_by_id <> id AND used_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_refresh_outstanding
    ON refresh_tokens(session_id)
    WHERE used_at IS NULL AND revoked_at IS NULL;

CREATE INDEX idx_refresh_session
    ON refresh_tokens(session_id);
