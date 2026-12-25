-- M04: meeting_rooms, equipment, operating hours 30-min alignment, and room_unavailability overlap exclusion.
-- Precondition verified on dev DB (2026-12-25): all M04-related tables are empty.

ALTER TABLE meeting_rooms
    ADD COLUMN display_order INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_rooms_display_order CHECK (display_order >= 0),
    ALTER COLUMN status SET DEFAULT 'INACTIVE',
    ADD CONSTRAINT ck_rooms_code_format
        CHECK (code = UPPER(BTRIM(code)) AND code ~ '^[A-Z0-9_-]{1,50}$');

CREATE UNIQUE INDEX uq_meeting_rooms_code_ci
    ON meeting_rooms (UPPER(BTRIM(code)));

ALTER TABLE equipment
    ADD COLUMN code VARCHAR(50) NOT NULL,
    ADD CONSTRAINT ck_equipment_code_format
        CHECK (code = UPPER(BTRIM(code)) AND code ~ '^[A-Z0-9_-]{1,50}$');

CREATE UNIQUE INDEX uq_equipment_code_ci
    ON equipment (UPPER(BTRIM(code)));

ALTER TABLE default_operating_hours
    ADD CONSTRAINT ck_default_hours_slot CHECK (
        is_closed = TRUE OR (
            EXTRACT(MINUTE FROM open_time) IN (0, 30) AND EXTRACT(SECOND FROM open_time) = 0
            AND EXTRACT(MINUTE FROM close_time) IN (0, 30) AND EXTRACT(SECOND FROM close_time) = 0
        )
    );

ALTER TABLE room_operating_hours
    ADD CONSTRAINT ck_room_hours_slot CHECK (
        is_closed = TRUE OR (
            EXTRACT(MINUTE FROM open_time) IN (0, 30) AND EXTRACT(SECOND FROM open_time) = 0
            AND EXTRACT(MINUTE FROM close_time) IN (0, 30) AND EXTRACT(SECOND FROM close_time) = 0
        )
    );

ALTER TABLE room_unavailability
    ADD CONSTRAINT ex_room_unavailability_overlap
    EXCLUDE USING gist (
        room_id WITH =,
        tstzrange(start_at, end_at, '[)') WITH &&
    )
    WHERE (revoked_at IS NULL);
