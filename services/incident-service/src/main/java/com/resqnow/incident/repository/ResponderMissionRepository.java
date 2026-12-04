package com.resqnow.incident.repository;

import com.resqnow.incident.entity.ResponderMission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResponderMissionRepository extends JpaRepository<ResponderMission, UUID> {

    Optional<ResponderMission> findByResponderIdAndIncidentId(UUID responderId, UUID incidentId);

    Optional<ResponderMission> findByResponderIdAndIncidentIdAndCompletedAtIsNull(UUID responderId, UUID incidentId);

    List<ResponderMission> findByIncidentId(UUID incidentId);

    List<ResponderMission> findByIncidentIdAndCompletedAtIsNull(UUID incidentId);

    List<ResponderMission> findByResponderIdAndCompletedAtIsNull(UUID responderId);

    @Modifying
    @Query(value = """
        UPDATE responder_missions
        SET route_raw = CASE
            WHEN route_raw IS NULL THEN ST_SetSRID(
                ST_MakeLine(
                    ST_MakePoint(:longitude, :latitude),
                    ST_MakePoint(:longitude, :latitude)
                ),
                4326
            )
            ELSE ST_AddPoint(route_raw, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326))
        END
        WHERE id = :missionId
          AND completed_at IS NULL
        """, nativeQuery = true)
    int appendPointToRoute(
        @Param("missionId") UUID missionId,
        @Param("latitude") double latitude,
        @Param("longitude") double longitude
    );

    @Modifying
    @Query(value = """
        UPDATE responder_missions
        SET route_simplified = ST_Simplify(route_raw, :tolerance)
        WHERE id = :missionId
          AND route_raw IS NOT NULL
        """, nativeQuery = true)
    void simplifyRoute(@Param("missionId") UUID missionId, @Param("tolerance") double tolerance);

    @Query(value = """
        SELECT ST_Length(route_raw::geography)
        FROM responder_missions
        WHERE id = :missionId
        """, nativeQuery = true)
    Double getRouteLengthMeters(@Param("missionId") UUID missionId);

    @Query(value = """
        SELECT ST_AsGeoJSON(route_raw)
        FROM responder_missions
        WHERE id = :missionId
          AND route_raw IS NOT NULL
        """, nativeQuery = true)
    String getRouteGeoJson(@Param("missionId") UUID missionId);
}
