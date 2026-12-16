CREATE TABLE IF NOT EXISTS coordinates (
    id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    x      DOUBLE PRECISION NOT NULL,
    y      INTEGER NOT NULL,
    CONSTRAINT chk_coordinates_id_positive CHECK (id > 0),
    CONSTRAINT chk_coordinates_x_max CHECK (x <= 862),
    CONSTRAINT chk_coordinates_y_min CHECK (y > -860)
);

CREATE TABLE IF NOT EXISTS vehicle (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name              VARCHAR(500) NOT NULL,
    coordinates_id    BIGINT NOT NULL REFERENCES coordinates(id),
    creation_date     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    type              VARCHAR(20),
    engine_power      DOUBLE PRECISION NOT NULL,
    number_of_wheels  BIGINT,
    capacity          BIGINT NOT NULL,
    distance_travelled REAL NOT NULL,
    fuel_consumption  DOUBLE PRECISION NOT NULL,
    fuel_type         VARCHAR(20),

    CONSTRAINT chk_vehicle_id_positive CHECK (id > 0),
    CONSTRAINT chk_vehicle_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT chk_engine_power_positive CHECK (engine_power > 0),
    CONSTRAINT chk_wheels_positive CHECK (number_of_wheels IS NULL OR number_of_wheels > 0),
    CONSTRAINT chk_capacity_positive CHECK (capacity > 0),
    CONSTRAINT chk_distance_positive CHECK (distance_travelled > 0),
    CONSTRAINT chk_fuel_consumption_positive CHECK (fuel_consumption > 0),
    CONSTRAINT chk_type_enum CHECK (type IS NULL OR type IN ('DRONE','BOAT','SHIP','BICYCLE')),
    CONSTRAINT chk_fueltype_enum CHECK (fuel_type IS NULL OR fuel_type IN ('GASOLINE','KEROSENE','ELECTRICITY','NUCLEAR','ANTIMATTER'))
);

ALTER TABLE vehicle ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_vehicle_name ON vehicle (name);
CREATE INDEX IF NOT EXISTS idx_vehicle_coordinates ON vehicle (coordinates_id);

CREATE TABLE IF NOT EXISTS app_user (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username       VARCHAR(100) NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(20) NOT NULL,
    CONSTRAINT uk_app_user_username UNIQUE (username),
    CONSTRAINT chk_app_user_role CHECK (role IN ('USER', 'ADMIN'))
);

CREATE TABLE IF NOT EXISTS import_operation (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT NOT NULL REFERENCES app_user(id),
    status         VARCHAR(20) NOT NULL,
    file_name      VARCHAR(500),
    storage_key    VARCHAR(500),
    added_count    INTEGER,
    total_rows     INTEGER,
    error_message  VARCHAR(4000),
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    completed_at   TIMESTAMP WITH TIME ZONE,
    CONSTRAINT chk_import_status CHECK (status IN ('RUNNING', 'SUCCESS', 'FAILED')),
    CONSTRAINT chk_import_added_count CHECK (added_count IS NULL OR added_count >= 0)
);

CREATE INDEX IF NOT EXISTS idx_import_operation_user ON import_operation (user_id);
CREATE INDEX IF NOT EXISTS idx_import_operation_created ON import_operation (created_at);

CREATE TABLE IF NOT EXISTS storage_cleanup_task (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    object_key     VARCHAR(500) NOT NULL,
    bucket         VARCHAR(200) NOT NULL,
    attempts       INTEGER NOT NULL DEFAULT 0,
    max_attempts   INTEGER NOT NULL DEFAULT 10,
    last_error     VARCHAR(4000),
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    status         VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    CONSTRAINT chk_storage_cleanup_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX IF NOT EXISTS idx_storage_cleanup_task_status_next ON storage_cleanup_task (status, next_attempt_at);
CREATE INDEX IF NOT EXISTS idx_storage_cleanup_task_created ON storage_cleanup_task (created_at);

ALTER TABLE storage_cleanup_task DROP CONSTRAINT IF EXISTS chk_storage_cleanup_status;
ALTER TABLE storage_cleanup_task ADD CONSTRAINT chk_storage_cleanup_status
    CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'));

ALTER TABLE import_operation ADD COLUMN IF NOT EXISTS storage_key VARCHAR(500);