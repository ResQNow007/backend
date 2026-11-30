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

    List<ResponderMission> findByIncidentId(UUID incidentId);

    /**
     * Simplifie le trajet brut avec l'algorithme Douglas-Peucker (ST_Simplify).
     * Référence cours : Slides 80-81.
     */
    @Modifying
    @Query(value = """
        UPDATE responder_missions
        SET route_simplified = ST_Simplify(route_raw, :tolerance)
        WHERE id = :missionId
          AND route_raw IS NOT NULL
        """, nativeQuery = true)
    void simplifyRoute(@Param("missionId") UUID missionId, @Param("tolerance") double tolerance);

    /**
     * Calcule la longueur réelle du trajet en mètres (ST_Length sur geography).
     * Référence cours : Slides 79-81.
     */
    @Query(value = """
        SELECT ST_Length(route_raw::geography)
        FROM responder_missions
        WHERE id = :missionId
        """, nativeQuery = true)
    Double getRouteLengthMeters(@Param("missionId") UUID missionId);
}
