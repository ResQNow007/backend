package com.resqnow.incident.repository;

import com.resqnow.incident.entity.RescueZone;
import com.resqnow.incident.enums.RiskLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RescueZoneRepository extends JpaRepository<RescueZone, UUID> {

    List<RescueZone> findAllByOrderByCreatedAtDesc();

    List<RescueZone> findByActiveOrderByCreatedAtDesc(boolean active);

    List<RescueZone> findByRiskLevelOrderByCreatedAtDesc(RiskLevel riskLevel);

    List<RescueZone> findByActiveAndRiskLevelOrderByCreatedAtDesc(boolean active, RiskLevel riskLevel);

    /**
     * Trouve les zones de secours actives qui couvrent/contiennent un point donné (ST_Covers).
     * Ordonnées par niveau de risque décroissant (CRITICAL > HIGH > MEDIUM > LOW),
     * puis par surface croissante (zone la plus spécifique en premier).
     */
    @Query(value = """
        SELECT z.*
        FROM rescue_zones z
        WHERE z.active = true
          AND ST_Covers(z.geom, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326))
        ORDER BY
          CASE z.risk_level
            WHEN 'CRITICAL' THEN 4
            WHEN 'HIGH' THEN 3
            WHEN 'MEDIUM' THEN 2
            WHEN 'LOW' THEN 1
            ELSE 0
          END DESC,
          ST_Area(z.geom::geography) ASC,
          z.created_at DESC
        """, nativeQuery = true)
    List<RescueZone> findActiveZonesContainingPoint(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude
    );

    /**
     * Trouve les zones de secours actives qui contiennent strictement un point donné (ST_Contains).
     */
    @Query(value = """
        SELECT z.*
        FROM rescue_zones z
        WHERE z.active = true
          AND ST_Contains(z.geom, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326))
        ORDER BY z.created_at DESC
        """, nativeQuery = true)
    List<RescueZone> findZonesContainingPoint(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude
    );

    /**
     * Trouve les zones actives qui intersectent un périmètre de sécurité (buffer en mètres).
     */
    @Query(value = """
        SELECT z.*
        FROM rescue_zones z
        WHERE z.active = true
          AND ST_Intersects(
            z.geom,
            ST_Buffer(
                ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                :bufferMeters
            )::geometry
        )
        ORDER BY z.created_at DESC
        """, nativeQuery = true)
    List<RescueZone> findZonesIntersectingBuffer(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("bufferMeters") double bufferMeters
    );

    /**
     * Trouve les zones actives qui intersectent une géométrie GeoJSON donnée.
     */
    @Query(value = """
        SELECT z.*
        FROM rescue_zones z
        WHERE z.active = true
          AND ST_Intersects(z.geom, ST_SetSRID(ST_GeomFromGeoJSON(:geoJson), 4326))
        ORDER BY z.created_at DESC
        """, nativeQuery = true)
    List<RescueZone> findZonesIntersectingGeoJson(@Param("geoJson") String geoJson);
}

