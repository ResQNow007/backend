-- ============================================================================
-- V4: RescueZone lifecycle fields & Incident geographic zone association
-- ============================================================================

ALTER TABLE rescue_zones
    ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE DEFAULT now(),
    ADD COLUMN IF NOT EXISTS created_by UUID;

CREATE INDEX IF NOT EXISTS idx_rescue_zones_active_risk
    ON rescue_zones (active, risk_level);

ALTER TABLE incidents
    ADD COLUMN IF NOT EXISTS rescue_zone_id UUID,
    ADD COLUMN IF NOT EXISTS rescue_zone_name VARCHAR(100),
    ADD COLUMN IF NOT EXISTS zone_risk_level VARCHAR(20),
    ADD COLUMN IF NOT EXISTS matched_zones_count INTEGER;

CREATE INDEX IF NOT EXISTS idx_incidents_rescue_zone_id
    ON incidents (rescue_zone_id);
