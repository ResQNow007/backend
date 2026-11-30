-- ============================================================================
-- V2: Optimisation Avancée — Tuilage Spatial (ST_GeoHash) & CLUSTER
-- Réf: Cours Pr. Cherradi — Slides 91-96
-- ============================================================================

-- 1. Tuilage GeoHash automatique (Slide 93)
ALTER TABLE user_locations
    ADD COLUMN tile TEXT GENERATED ALWAYS AS (ST_GeoHash(location::geometry, 6)) STORED;

CREATE INDEX idx_user_locations_tile ON user_locations (tile text_pattern_ops);

-- 2. Réorganisation physique des données sur disque selon l'index spatial GiST (Slides 94-95)
CLUSTER user_locations USING idx_user_locations_location_gist;
