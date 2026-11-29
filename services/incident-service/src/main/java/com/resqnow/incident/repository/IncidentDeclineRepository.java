package com.resqnow.incident.repository;

import com.resqnow.incident.entity.IncidentDecline;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface IncidentDeclineRepository extends JpaRepository<IncidentDecline, UUID> {

    boolean existsByIncidentIdAndResponderId(UUID incidentId, UUID responderId);
}
