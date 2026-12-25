-- Case-insensitive unique codes for buildings and floors (covering both ACTIVE and INACTIVE rows).
-- Fails safely without modifying data if duplicate rows already exist.
CREATE UNIQUE INDEX uq_buildings_code_ci
    ON buildings (UPPER(BTRIM(code)));

CREATE UNIQUE INDEX uq_floors_building_code_ci
    ON floors (building_id, UPPER(BTRIM(code)));
