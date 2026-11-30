package com.resqnow.incident.repository;

import com.resqnow.incident.entity.Incident;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select incident from Incident incident where incident.id = :id")
    Optional<Incident> findByIdForUpdate(@Param("id") UUID id);

    List<Incident> findByUserIdOrderByCreatedAtDesc(UUID userId);

    /**
     * Recherche spatiale optimisée avec PostGIS : ST_DWithin + KNN (<->).
     *
     * - ST_DWithin utilise le test sur les boîtes englobantes (MBR) via l'index GiST
     *   au lieu d'un Sequential Scan complet (Slides 45-50).
     * - L'opérateur <-> implémente l'algorithme K-NN (Best-First Search, Slide 76).
     * - Le cast ::geography assure un calcul en mètres sur le sphéroïde WGS84.
     *
     * Complexité : O(log N) au lieu de O(N) avec la formule d'Haversine brute.
     */
    @Query(value = """
        SELECT i.*
        FROM incidents i
        WHERE i.status IN ('SEARCHING', 'IN_PROGRESS')
          AND ST_DWithin(
              i.location,
              ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
              :radiusMeters
          )
        ORDER BY i.location <-> ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)
        """, nativeQuery = true)
    List<Incident> findActiveIncidentsNearby(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("radiusMeters") double radiusMeters
    );

    /**
     * Requête topologique DE-9IM : incidents actifs à l'intérieur d'une zone à risque critique.
     * Illustre ST_Within (Slide 38-41, <<SpatialRelationship>> +within).
     */
    @Query(value = """
        SELECT i.*
        FROM incidents i
        JOIN rescue_zones z ON ST_Within(i.location, z.geom)
        WHERE z.risk_level = :riskLevel
          AND i.status IN ('SEARCHING', 'IN_PROGRESS')
        ORDER BY i.created_at DESC
        """, nativeQuery = true)
    List<Incident> findActiveIncidentsInZonesByRiskLevel(@Param("riskLevel") String riskLevel);

    /**
     * Génération dynamique d'un périmètre de sécurité via ST_Buffer.
     * Retourne le GeoJSON du buffer autour d'un incident (Slide 44, 79).
     */
    @Query(value = """
        SELECT ST_AsGeoJSON(
            ST_Buffer(i.location::geography, :bufferMeters)::geometry
        )
        FROM incidents i
        WHERE i.id = :incidentId
        """, nativeQuery = true)
    String getIncidentSecurityPerimeter(
        @Param("incidentId") UUID incidentId,
        @Param("bufferMeters") double bufferMeters
    );
}
