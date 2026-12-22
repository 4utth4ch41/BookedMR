
-- Buildings
CREATE TABLE buildings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    display_order INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_buildings_status
        CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_buildings_code
        CHECK (BTRIM(code) <> ''),
    CONSTRAINT ck_buildings_name
        CHECK (BTRIM(name) <> ''),
    CONSTRAINT ck_buildings_order
        CHECK (display_order >= 0)
);


-- Floors
CREATE TABLE floors (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    building_id BIGINT NOT NULL REFERENCES buildings(id),
    code VARCHAR(50) NOT NULL,
    name VARCHAR(100) NOT NULL,
    display_order INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_floors_building_code
        UNIQUE (building_id, code),
    CONSTRAINT ck_floors_status
        CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_floors_code
        CHECK (BTRIM(code) <> ''),
    CONSTRAINT ck_floors_name
        CHECK (BTRIM(name) <> ''),
    CONSTRAINT ck_floors_order
        CHECK (display_order >= 0)
);


-- Meeting rooms
CREATE TABLE meeting_rooms (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    floor_id BIGINT NOT NULL REFERENCES floors(id),
    code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    capacity INTEGER NOT NULL,
    description TEXT,
    image_path VARCHAR(500),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_rooms_floor_code
        UNIQUE (floor_id, code),
    CONSTRAINT ck_rooms_capacity
        CHECK (capacity > 0),
    CONSTRAINT ck_rooms_status
        CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_rooms_code
        CHECK (BTRIM(code) <> ''),
    CONSTRAINT ck_rooms_name
        CHECK (BTRIM(name) <> '')
);


-- Equipment master
CREATE TABLE equipment (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_equipment_name
        CHECK (BTRIM(name) <> ''),
    CONSTRAINT ck_equipment_status
        CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE UNIQUE INDEX uq_equipment_name
    ON equipment(LOWER(BTRIM(name)));


-- Room and equipment relationship
CREATE TABLE room_equipment (
    room_id BIGINT NOT NULL REFERENCES meeting_rooms(id),
    equipment_id BIGINT NOT NULL REFERENCES equipment(id),
    quantity INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (room_id, equipment_id),

    CONSTRAINT ck_room_equipment_quantity
        CHECK (quantity > 0)
);
