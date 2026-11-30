-- ============================================================================
-- Démonstration EXPLAIN ANALYZE : Sans index spatial vs Avec index GiST
-- Réf: Cours Pr. Cherradi — Slides 45-50 (Complexité O(N) vs O(log N))
-- Base cible : resqnow_incident
-- ============================================================================

-- 1. Requête SANS index spatial (Sequential Scan + formule Haversine O(N))
EXPLAIN ANALYZE
SELECT i.id
FROM incidents i
WHERE i.status IN ('SEARCHING', 'IN_PROGRESS')
  AND 6371000 * ACOS(LEAST(1.0, GREATEST(-1.0,
      COS(RADIANS(33.59)) * COS(RADIANS(i.latitude))
      * COS(RADIANS(i.longitude) - RADIANS(-7.62))
      + SIN(RADIANS(33.59)) * SIN(RADIANS(i.latitude))
  ))) <= 1000;

-- 2. Requête AVEC Index GiST + ST_DWithin + KNN <-> (Index Scan O(log N))
EXPLAIN ANALYZE
SELECT i.id
FROM incidents i
WHERE i.status IN ('SEARCHING', 'IN_PROGRESS')
  AND ST_DWithin(
      i.location,
      ST_SetSRID(ST_MakePoint(-7.62, 33.59), 4326)::geography,
      1000
  )
ORDER BY i.location <-> ST_SetSRID(ST_MakePoint(-7.62, 33.59), 4326);

-- 3. Requête Topologique DE-9IM : Incidents dans les zones critiques (ST_Within)
EXPLAIN ANALYZE
SELECT i.id AS incident_id, i.description, z.name AS zone_nom, z.risk_level
FROM incidents i
JOIN rescue_zones z ON ST_Within(i.location, z.geom)
WHERE z.risk_level = 'CRITICAL'
  AND i.status = 'SEARCHING';

-- 4. Périmètre de sécurité dynamique (ST_Buffer 500m)
EXPLAIN ANALYZE
SELECT i.id AS incident_id,
       ST_AsGeoJSON(ST_Buffer(i.location::geography, 500)::geometry) AS perimetre_securite
FROM incidents i
LIMIT 10;
