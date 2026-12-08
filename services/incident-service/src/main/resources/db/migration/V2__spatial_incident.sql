-- ============================================================================
-- V2: Spatialisation complète de incident-service (PostGIS + GiST)
-- Réf: Cours Pr. Cherradi — Slides 17-25, 45-50, 76
-- ============================================================================

-- 1. Activer l'extension PostGIS
CREATE EXTENSION IF NOT EXISTS postgis;

-- 2. Ajouter la colonne géométrique native GEOMETRY(Point, 4326)
ALTER TABLE incidents
    ADD COLUMN location GEOMETRY(Point, 4326);

-- 3. Peupler la géométrie à partir des colonnes latitude/longitude existantes
UPDATE incidents
SET location = ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)
WHERE location IS NULL;

-- 4. Rendre la colonne géométrique obligatoire
ALTER TABLE incidents
    ALTER COLUMN location SET NOT NULL;

-- 5. Créer l'index spatial GiST (R-Tree) — Slides 45-76
CREATE INDEX idx_incidents_location_gist ON incidents USING GIST (location);

-- ============================================================================
-- 6. Table rescue_zones : Polygones de zones de secours / casernes
--    Illustre les types OGC POLYGON, ST_Within, ST_Intersects (Slides 38-41)
-- ============================================================================
CREATE TABLE rescue_zones (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL,
    risk_level  VARCHAR(20) NOT NULL,
    description TEXT,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    geom        GEOMETRY(Polygon, 4326) NOT NULL,
    CONSTRAINT chk_rescue_zone_risk_level CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL'))
);

CREATE INDEX idx_rescue_zones_gist ON rescue_zones USING GIST (geom);

-- ============================================================================
-- 7. Table responder_missions : LineStrings des trajets secouristes
--    Illustre ST_Length, ST_Simplify (Douglas-Peucker), Slides 80-81
-- ============================================================================
CREATE TABLE responder_missions (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    responder_id     UUID NOT NULL,
    incident_id      UUID NOT NULL REFERENCES incidents(id),
    started_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    completed_at     TIMESTAMP WITH TIME ZONE,
    route_raw        GEOMETRY(LineString, 4326),
    route_simplified GEOMETRY(LineString, 4326),
    CONSTRAINT uk_mission_responder_incident UNIQUE (responder_id, incident_id)
);

CREATE INDEX idx_responder_missions_incident_id ON responder_missions (incident_id);
CREATE INDEX idx_responder_missions_route_gist ON responder_missions USING GIST (route_raw);
