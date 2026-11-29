CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE user_locations (
    user_id UUID PRIMARY KEY,
    location GEOGRAPHY(POINT, 4326) NOT NULL,
    accuracy DOUBLE PRECISION NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT chk_location_accuracy CHECK (accuracy >= 0)
);

CREATE INDEX idx_user_locations_location_gist ON user_locations USING GIST (location);
CREATE INDEX idx_user_locations_updated_at ON user_locations (updated_at);

CREATE TABLE responder_availability (
    responder_id UUID PRIMARY KEY,
    is_available BOOLEAN NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_responder_availability_available ON responder_availability (is_available)
    WHERE is_available = TRUE;
