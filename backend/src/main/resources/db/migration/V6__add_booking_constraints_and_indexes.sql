
-- Required for equality operators in GiST constraints
CREATE EXTENSION IF NOT EXISTS btree_gist;


-- Prevent overlapping bookings for the same room
ALTER TABLE bookings
ADD CONSTRAINT ex_bookings_room_overlap
EXCLUDE USING gist (
    room_id WITH =,
    tstzrange(start_at, end_at, '[)') WITH &&
)
WHERE (status IN ('CONFIRMED', 'COMPLETED'));


-- Prevent overlapping bookings for the same user
ALTER TABLE bookings
ADD CONSTRAINT ex_bookings_user_overlap
EXCLUDE USING gist (
    user_id WITH =,
    tstzrange(start_at, end_at, '[)') WITH &&
)
WHERE (status IN ('CONFIRMED', 'COMPLETED'));


-- User management
CREATE INDEX idx_users_role_status
    ON users(role, status);


-- Building and room search
CREATE INDEX idx_buildings_status
    ON buildings(status);

CREATE INDEX idx_floors_building_status
    ON floors(building_id, status);

CREATE INDEX idx_rooms_floor_status
    ON meeting_rooms(floor_id, status);

CREATE INDEX idx_rooms_capacity
    ON meeting_rooms(capacity);

CREATE INDEX idx_room_equipment_equipment
    ON room_equipment(equipment_id);


-- Maintenance period search
CREATE INDEX idx_unavailability_room_period
    ON room_unavailability(room_id, start_at, end_at)
    WHERE revoked_at IS NULL;


-- Daily quota calculation
CREATE INDEX idx_bookings_user_date_status
    ON bookings(user_id, booking_date, status);


-- Daily room availability
CREATE INDEX idx_bookings_room_start
    ON bookings(room_id, start_at);

CREATE INDEX idx_bookings_date_status
    ON bookings(booking_date, status);


-- Quota policy relationship
CREATE INDEX idx_bookings_quota_policy
    ON bookings(quota_policy_id);


-- Booking history
CREATE INDEX idx_booking_history_booking_created
    ON booking_history(booking_id, created_at DESC);


-- Find bookings awaiting completion
CREATE INDEX idx_bookings_confirmed_end
    ON bookings(end_at)
    WHERE status = 'CONFIRMED';
