
-- Default weekly operating hours
CREATE TABLE default_operating_hours (
    day_of_week SMALLINT PRIMARY KEY,
    open_time TIME,
    close_time TIME,
    is_closed BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_default_hours_day
        CHECK (day_of_week BETWEEN 1 AND 7),

    CONSTRAINT ck_default_hours_time CHECK (
        (is_closed = TRUE
            AND open_time IS NULL
            AND close_time IS NULL)
        OR
        (is_closed = FALSE
            AND open_time IS NOT NULL
            AND close_time IS NOT NULL
            AND open_time < close_time)
    )
);


-- Room-specific weekly operating hours
CREATE TABLE room_operating_hours (
    room_id BIGINT NOT NULL REFERENCES meeting_rooms(id),
    day_of_week SMALLINT NOT NULL,
    open_time TIME,
    close_time TIME,
    is_closed BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (room_id, day_of_week),

    CONSTRAINT ck_room_hours_day
        CHECK (day_of_week BETWEEN 1 AND 7),

    CONSTRAINT ck_room_hours_time CHECK (
        (is_closed = TRUE
            AND open_time IS NULL
            AND close_time IS NULL)
        OR
        (is_closed = FALSE
            AND open_time IS NOT NULL
            AND close_time IS NOT NULL
            AND open_time < close_time)
    )
);


-- Temporary room closure and maintenance
CREATE TABLE room_unavailability (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    room_id BIGINT NOT NULL REFERENCES meeting_rooms(id),
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_by BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    revoked_by BIGINT REFERENCES users(id),

    CONSTRAINT ck_unavailability_period
        CHECK (end_at > start_at),

    CONSTRAINT ck_unavailability_reason
        CHECK (BTRIM(reason) <> ''),

    CONSTRAINT ck_unavailability_revocation CHECK (
        (revoked_at IS NULL AND revoked_by IS NULL)
        OR
        (revoked_at IS NOT NULL AND revoked_by IS NOT NULL)
    )
);
