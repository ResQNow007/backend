package com.resqnow.geolocation.repository;

import com.resqnow.geolocation.entity.UserLocation;
import com.resqnow.geolocation.model.NearbyResponderProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface UserLocationRepository extends JpaRepository<UserLocation, UUID> {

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
        ORDER BY "distanceMeters" ASC
        """, nativeQuery = true)
    List<NearbyResponderProjection> findAvailableRespondersNearby(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("radiusMeters") double radiusMeters,
        @Param("freshnessThreshold") Instant freshnessThreshold
    );
}
