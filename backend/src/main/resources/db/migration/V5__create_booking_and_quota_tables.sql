
-- Versioned daily quota policies
CREATE TABLE booking_quota_policies (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    daily_limit_minutes INTEGER NOT NULL,
    effective_from DATE NOT NULL UNIQUE,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_quota_limit CHECK (
        daily_limit_minutes > 0
        AND daily_limit_minutes <= 1440
        AND MOD(daily_limit_minutes, 30) = 0
    )
);


-- Meeting room bookings
CREATE TABLE bookings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    user_id BIGINT NOT NULL REFERENCES users(id),
    room_id BIGINT NOT NULL REFERENCES meeting_rooms(id),
    quota_policy_id BIGINT NOT NULL
        REFERENCES booking_quota_policies(id),

    booking_date DATE NOT NULL,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,

    title VARCHAR(200) NOT NULL,
    participant_count INTEGER NOT NULL,
    description TEXT,

    status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED',

    cancelled_at TIMESTAMPTZ,
    cancelled_by BIGINT REFERENCES users(id),
    cancellation_reason VARCHAR(500),

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT ck_bookings_status CHECK (
        status IN ('CONFIRMED', 'CANCELLED', 'COMPLETED')
    ),

    CONSTRAINT ck_bookings_title
        CHECK (BTRIM(title) <> ''),

    CONSTRAINT ck_bookings_participants
        CHECK (participant_count > 0),

    CONSTRAINT ck_bookings_duration CHECK (
        end_at - start_at >= INTERVAL '30 minutes'
        AND end_at - start_at <= INTERVAL '120 minutes'
    ),

    CONSTRAINT ck_bookings_start_slot CHECK (
        EXTRACT(MINUTE FROM
            (start_at AT TIME ZONE 'Asia/Bangkok')) IN (0, 30)
        AND EXTRACT(SECOND FROM
            (start_at AT TIME ZONE 'Asia/Bangkok')) = 0
    ),

    CONSTRAINT ck_bookings_end_slot CHECK (
        EXTRACT(MINUTE FROM
            (end_at AT TIME ZONE 'Asia/Bangkok')) IN (0, 30)
        AND EXTRACT(SECOND FROM
            (end_at AT TIME ZONE 'Asia/Bangkok')) = 0
    ),

    CONSTRAINT ck_bookings_same_day CHECK (
        booking_date =
            (start_at AT TIME ZONE 'Asia/Bangkok')::DATE
        AND booking_date =
            (end_at AT TIME ZONE 'Asia/Bangkok')::DATE
    ),

    CONSTRAINT ck_bookings_cancellation CHECK (
        (
            status = 'CANCELLED'
            AND cancelled_at IS NOT NULL
            AND cancelled_at < start_at
        )
        OR
        (
            status <> 'CANCELLED'
            AND cancelled_at IS NULL
            AND cancelled_by IS NULL
            AND cancellation_reason IS NULL
        )
    ),

    CONSTRAINT ck_bookings_version
        CHECK (version >= 0)
);


-- Booking change history
CREATE TABLE booking_history (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id BIGINT NOT NULL REFERENCES bookings(id),
    changed_by BIGINT REFERENCES users(id),
    action VARCHAR(30) NOT NULL,
    previous_data JSONB,
    new_data JSONB NOT NULL,
    reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_booking_history_action CHECK (
        action IN (
            'CREATED',
            'MODIFIED',
            'CANCELLED',
            'AUTO_CANCELLED',
            'COMPLETED'
        )
    )
);
