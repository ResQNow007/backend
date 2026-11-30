package com.resqnow.incident.repository;

import com.resqnow.incident.entity.RescueZone;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RescueZoneRepository extends JpaRepository<RescueZone, UUID> {

    /**
     * Trouve les zones de secours qui contiennent un point donné.
     * Illustre ST_Contains (relation topologique DE-9IM, Slides 38-41).
     */
    @Query(value = """
        SELECT z.*
        FROM rescue_zones z
        WHERE ST_Contains(z.geom, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326))
        """, nativeQuery = true)
    List<RescueZone> findZonesContainingPoint(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude
    );

    /**
     * Trouve les zones qui intersectent un périmètre de sécurité (buffer).
     * Illustre ST_Intersects + ST_Buffer (Slide 44, 79).
     */
    @Query(value = """
        SELECT z.*
        FROM rescue_zones z
        WHERE ST_Intersects(
            z.geom,
            ST_Buffer(
                ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                :bufferMeters
            )::geometry
        )
        """, nativeQuery = true)
    List<RescueZone> findZonesIntersectingBuffer(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("bufferMeters") double bufferMeters
    );

    List<RescueZone> findByRiskLevel(String riskLevel);
}
