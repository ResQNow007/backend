CREATE TABLE incidents (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    description TEXT,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT chk_incident_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_incident_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT chk_incident_status CHECK (status IN ('SEARCHING', 'IN_PROGRESS', 'RESOLVED', 'CANCELLED'))
);

CREATE INDEX idx_incidents_user_created_at ON incidents (user_id, created_at DESC);
CREATE INDEX idx_incidents_status_created_at ON incidents (status, created_at DESC);

CREATE TABLE incident_responders (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents(id),
    responder_id UUID NOT NULL,
    status VARCHAR(30) NOT NULL,
    accepted_at TIMESTAMP WITH TIME ZONE NOT NULL,
    arrived_at TIMESTAMP WITH TIME ZONE,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_incident_responder UNIQUE (incident_id, responder_id),
    CONSTRAINT chk_incident_responder_status CHECK (status IN ('ACCEPTED', 'EN_ROUTE', 'ARRIVED', 'WITHDRAWN'))
);

CREATE INDEX idx_incident_responders_incident_id ON incident_responders (incident_id);
CREATE INDEX idx_incident_responders_responder_id ON incident_responders (responder_id);

-- A decline is recorded separately because DECLINED is not a participant status.
CREATE TABLE incident_declines (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents(id),
    responder_id UUID NOT NULL,
    declined_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_incident_decline UNIQUE (incident_id, responder_id)
);
