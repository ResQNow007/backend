-- ============================================================================
-- V3: Transactional Outbox Pattern & Functional Geography Index
-- ============================================================================

-- 1. Table outbox_events for reliable asynchronous Kafka publishing
CREATE TABLE outbox_events (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id   UUID NOT NULL,
    event_type     VARCHAR(50) NOT NULL,
    payload        TEXT NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    published      BOOLEAN NOT NULL DEFAULT FALSE,
    published_at   TIMESTAMPTZ
);

-- 2. Partial index to speed up polling of unpublished outbox events
CREATE INDEX idx_outbox_unpublished ON outbox_events (created_at) WHERE published = FALSE;

-- 3. Functional spatial index on geography cast (Compromise 6)
CREATE INDEX idx_incidents_location_geog ON incidents USING GIST ((location::geography));
