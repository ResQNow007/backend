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

    @Query(value = """
        SELECT i.*
        FROM incidents i
        WHERE i.status IN ('SEARCHING', 'IN_PROGRESS')
          AND 6371000 * ACOS(LEAST(1.0, GREATEST(-1.0,
              COS(RADIANS(:latitude)) * COS(RADIANS(i.latitude))
              * COS(RADIANS(i.longitude) - RADIANS(:longitude))
              + SIN(RADIANS(:latitude)) * SIN(RADIANS(i.latitude))
          ))) <= :radiusMeters
        ORDER BY i.created_at DESC
        """, nativeQuery = true)
    List<Incident> findActiveIncidentsNearby(
        @Param("latitude") double latitude,
        @Param("longitude") double longitude,
        @Param("radiusMeters") double radiusMeters
    );
}
