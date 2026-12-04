package com.resqnow.geolocation.repository;

import com.resqnow.geolocation.entity.UserLocation;
import com.resqnow.geolocation.model.NearbyResponderProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface UserLocationRepository extends JpaRepository<UserLocation, UUID> {

    /**
     * Recherche des secouristes disponibles à proximité avec :
     * - ST_DWithin sur l'index GiST (filtrage MBR)
     * - Opérateur K-NN natif <-> (Best-First Search, Slide 76) pour le tri par distance
     */
    @Query(value = """
        SELECT ul.user_id AS "responderId",
               ST_Y(ul.location::geometry) AS "latitude",
               ST_X(ul.location::geometry) AS "longitude",
               ST_Distance(
                   ul.location,
                   ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
               ) AS "distanceMeters"
        FROM user_locations ul
        JOIN responder_availability ra ON ra.responder_id = ul.user_id
        WHERE ra.is_available = TRUE
          AND ul.updated_at >= :freshnessThreshold
          AND ST_DWithin(
              ul.location,
              ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
              :radiusMeters
          )
        ORDER BY ul.location <-> ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
        """, nativeQuery = true)
    List<NearbyResponderProjection> findAvailableRespondersNearby(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("radiusMeters") double radiusMeters,
        @Param("freshnessThreshold") Instant freshnessThreshold
    );

    @Modifying
    @Query(value = """
        INSERT INTO user_locations (user_id, location, accuracy, updated_at, version)
        VALUES (
            :userId,
            ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
            :accuracy,
            :updatedAt,
            0
        )
        ON CONFLICT (user_id) DO UPDATE
        SET location = EXCLUDED.location,
            accuracy = EXCLUDED.accuracy,
            updated_at = EXCLUDED.updated_at,
            version = user_locations.version + 1
        WHERE user_locations.updated_at <= EXCLUDED.updated_at
        """, nativeQuery = true)
    void upsertLocation(
        @Param("userId") UUID userId,
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("accuracy") double accuracy,
        @Param("updatedAt") Instant updatedAt
    );

    /**
     * Recherche par préfixe de tuile GeoHash (Slide 93).
     * Exploite l'index B-Tree text_pattern_ops sur la colonne générée tile.
     */
    @Query(value = """
        SELECT ul.*
        FROM user_locations ul
        WHERE ul.tile LIKE :tilePrefix || '%'
        """, nativeQuery = true)
    List<UserLocation> findByTilePrefix(@Param("tilePrefix") String tilePrefix);
}
