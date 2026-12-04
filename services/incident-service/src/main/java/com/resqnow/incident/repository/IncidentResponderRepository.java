package com.resqnow.incident.repository;

import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.enums.ResponderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentResponderRepository extends JpaRepository<IncidentResponder, UUID> {

    List<IncidentResponder> findByIncidentIdOrderByAcceptedAtAsc(UUID incidentId);

    List<IncidentResponder> findByResponderId(UUID responderId);

    Optional<IncidentResponder> findByIncidentIdAndResponderId(UUID incidentId, UUID responderId);

    boolean existsByIncidentIdAndResponderId(UUID incidentId, UUID responderId);

    boolean existsByIncidentIdAndStatusNotAndResponderIdNot(UUID incidentId, ResponderStatus status, UUID responderId);
}
