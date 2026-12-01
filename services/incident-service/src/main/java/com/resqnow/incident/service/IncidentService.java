package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.CreateIncidentRequest;
import com.resqnow.incident.dto.request.UpdateResponderStatusRequest;
import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentDecline;
import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.entity.OutboxEvent;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.exception.InvalidIncidentStateException;
import com.resqnow.incident.exception.ResourceAlreadyExistsException;
import com.resqnow.incident.exception.ResourceNotFoundException;
import com.resqnow.incident.exception.UnauthorizedOperationException;
import com.resqnow.incident.kafka.IncidentEventProducer;
import com.resqnow.incident.mapper.IncidentMapper;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.repository.IncidentDeclineRepository;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import com.resqnow.incident.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final IncidentResponderRepository responderRepository;
    private final IncidentDeclineRepository declineRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public IncidentResponse createIncident(UUID userId, CreateIncidentRequest request) {
        Incident incident = Incident.builder()
            .userId(userId)
            .description(normalizeDescription(request.description()))
            .latitude(request.latitude())
            .longitude(request.longitude())
            .location(IncidentMapper.toPoint(request.latitude(), request.longitude()))
            .status(IncidentStatus.SEARCHING)
            .build();

        IncidentResponse response = IncidentMapper.toResponse(incidentRepository.save(incident));
        saveOutboxEvent("INCIDENT_CREATED", response);

        return response;
    }

    @Transactional(readOnly = true)
    public IncidentResponse getIncident(UUID incidentId, CurrentUser currentUser) {
        Incident incident = getRequiredIncident(incidentId);
        ensureCanView(incident, currentUser);
        return IncidentMapper.toResponse(incident);
    }

    @Transactional(readOnly = true)
    public List<IncidentResponse> getMyIncidents(UUID userId) {
        return incidentRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
            .map(IncidentMapper::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<IncidentResponse> findActiveIncidentsNearby(double latitude, double longitude, double radiusKm) {
        if (radiusKm <= 0 || radiusKm > 100) {
            throw new IllegalArgumentException("Radius must be greater than 0 and no greater than 100 km");
        }
        return incidentRepository.findActiveIncidentsNearby(latitude, longitude, radiusKm * 1_000d).stream()
            .map(IncidentMapper::toResponse)
            .toList();
    }

    /**
     * Requête topologique : incidents actifs dans les zones à risque d'un niveau donné.
     * Illustre ST_Within (<<SpatialRelationship>>, Slides 38-41).
     */
    @Transactional(readOnly = true)
    public List<IncidentResponse> findActiveIncidentsInCriticalZones(String riskLevel) {
        return incidentRepository.findActiveIncidentsInZonesByRiskLevel(riskLevel).stream()
            .map(IncidentMapper::toResponse)
            .toList();
    }

    /**
     * Génère dynamiquement un périmètre de sécurité (ST_Buffer) autour d'un incident.
     * Retourne le GeoJSON du polygone buffer (Slide 44, 79).
     */
    @Transactional(readOnly = true)
    public String getSecurityPerimeter(UUID incidentId, double bufferMeters) {
        getRequiredIncident(incidentId); // ensure exists
        return incidentRepository.getIncidentSecurityPerimeter(incidentId, bufferMeters);
    }

    @Transactional(readOnly = true)
    public List<IncidentResponderResponse> getResponders(UUID incidentId, CurrentUser currentUser) {
        Incident incident = getRequiredIncident(incidentId);
        ensureCanView(incident, currentUser);
        return responderRepository.findByIncidentIdOrderByAcceptedAtAsc(incidentId).stream()
            .map(IncidentMapper::toResponderResponse)
            .toList();
    }

    /**
     * Locks the incident row so that concurrent acceptances see one coherent incident state.
     * The unique database constraint remains a second line of defence for a repeated request.
     */
    @Transactional
    public IncidentResponderResponse accept(UUID incidentId, UUID responderId) {
        Incident incident = getRequiredIncidentForUpdate(incidentId);
        ensureAcceptingParticipants(incident);

        if (declineRepository.existsByIncidentIdAndResponderId(incidentId, responderId)) {
            throw new InvalidIncidentStateException("This incident was already declined by the responder");
        }
        if (responderRepository.existsByIncidentIdAndResponderId(incidentId, responderId)) {
            throw new ResourceAlreadyExistsException("Responder already participates in this incident");
        }

        IncidentResponder responder = IncidentResponder.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .status(ResponderStatus.ACCEPTED)
            .acceptedAt(Instant.now())
            .build();

        if (incident.getStatus() == IncidentStatus.SEARCHING) {
            incident.setStatus(IncidentStatus.IN_PROGRESS);
        }

        return IncidentMapper.toResponderResponse(responderRepository.save(responder));
    }

    @Transactional
    public void decline(UUID incidentId, UUID responderId) {
        Incident incident = getRequiredIncidentForUpdate(incidentId);
        ensureAcceptingParticipants(incident);

        if (responderRepository.existsByIncidentIdAndResponderId(incidentId, responderId)) {
            throw new InvalidIncidentStateException("A participating responder cannot decline the incident");
        }
        if (declineRepository.existsByIncidentIdAndResponderId(incidentId, responderId)) {
            return;
        }

        declineRepository.save(IncidentDecline.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .declinedAt(Instant.now())
            .build());
    }

    @Transactional
    public IncidentResponderResponse updateResponderStatus(
        UUID incidentId,
        UUID responderId,
        UpdateResponderStatusRequest request
    ) {
        Incident incident = getRequiredIncidentForUpdate(incidentId);
        if (incident.getStatus() != IncidentStatus.IN_PROGRESS) {
            throw new InvalidIncidentStateException("Responder status cannot be updated for a non-active incident");
        }

        IncidentResponder responder = responderRepository
            .findByIncidentIdAndResponderId(incidentId, responderId)
            .orElseThrow(() -> new ResourceNotFoundException("Responder is not a participant in this incident"));

        validateStatusTransition(responder.getStatus(), request.status());
        responder.setStatus(request.status());
        if (request.status() == ResponderStatus.ARRIVED) {
            responder.setArrivedAt(Instant.now());
        }

        return IncidentMapper.toResponderResponse(responder);
    }

    @Transactional
    public IncidentResponse resolve(UUID incidentId, CurrentUser currentUser) {
        Incident incident = getRequiredIncidentForUpdate(incidentId);
        ensureCanManage(incident, currentUser, "Only the incident owner or a participant can resolve it");

        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            return IncidentMapper.toResponse(incident);
        }
        if (incident.getStatus() == IncidentStatus.CANCELLED) {
            throw new InvalidIncidentStateException("A cancelled incident cannot be resolved");
        }

        incident.setStatus(IncidentStatus.RESOLVED);
        incident.setResolvedAt(Instant.now());

        IncidentResponse response = IncidentMapper.toResponse(incident);
        saveOutboxEvent("INCIDENT_RESOLVED", response);
        return response;
    }

    @Transactional
    public IncidentResponse cancel(UUID incidentId, CurrentUser currentUser) {
        Incident incident = getRequiredIncidentForUpdate(incidentId);
        if (!currentUser.administrator() && !incident.getUserId().equals(currentUser.id())) {
            throw new UnauthorizedOperationException("Only the incident owner can cancel it");
        }
        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            throw new InvalidIncidentStateException("A resolved incident cannot be cancelled");
        }
        if (incident.getStatus() == IncidentStatus.CANCELLED) {
            return IncidentMapper.toResponse(incident);
        }

        incident.setStatus(IncidentStatus.CANCELLED);
        return IncidentMapper.toResponse(incident);
    }

    private Incident getRequiredIncident(UUID incidentId) {
        return incidentRepository.findById(incidentId)
            .orElseThrow(() -> new ResourceNotFoundException("Incident not found"));
    }

    private Incident getRequiredIncidentForUpdate(UUID incidentId) {
        return incidentRepository.findByIdForUpdate(incidentId)
            .orElseThrow(() -> new ResourceNotFoundException("Incident not found"));
    }

    private void ensureAcceptingParticipants(Incident incident) {
        if (incident.getStatus() == IncidentStatus.RESOLVED || incident.getStatus() == IncidentStatus.CANCELLED) {
            throw new InvalidIncidentStateException("This incident no longer accepts participants");
        }
    }

    private void ensureCanView(Incident incident, CurrentUser currentUser) {
        boolean isOwner = incident.getUserId().equals(currentUser.id());
        boolean isParticipant = responderRepository.existsByIncidentIdAndResponderId(incident.getId(), currentUser.id());
        if (!currentUser.administrator() && !isOwner && !isParticipant) {
            throw new UnauthorizedOperationException("You are not allowed to view this incident");
        }
    }

    private void ensureCanManage(Incident incident, CurrentUser currentUser, String message) {
        boolean isOwner = incident.getUserId().equals(currentUser.id());
        boolean isParticipant = responderRepository.existsByIncidentIdAndResponderId(incident.getId(), currentUser.id());
        if (!currentUser.administrator() && !isOwner && !isParticipant) {
            throw new UnauthorizedOperationException(message);
        }
    }

    private void validateStatusTransition(ResponderStatus currentStatus, ResponderStatus nextStatus) {
        if (nextStatus == ResponderStatus.ACCEPTED) {
            throw new InvalidIncidentStateException("ACCEPTED is set only when accepting an incident");
        }

        boolean valid = switch (currentStatus) {
            case ACCEPTED -> nextStatus == ResponderStatus.EN_ROUTE
                || nextStatus == ResponderStatus.ARRIVED
                || nextStatus == ResponderStatus.WITHDRAWN;
            case EN_ROUTE -> nextStatus == ResponderStatus.ARRIVED
                || nextStatus == ResponderStatus.WITHDRAWN;
            case ARRIVED -> nextStatus == ResponderStatus.WITHDRAWN;
            case WITHDRAWN -> false;
        };

        if (!valid) {
            throw new InvalidIncidentStateException(
                "Invalid responder status transition from " + currentStatus + " to " + nextStatus
            );
        }
    }

    private void saveOutboxEvent(String eventType, IncidentResponse response) {
        var event = new IncidentEventProducer.IncidentEvent(eventType, response);
        String payload = objectMapper.writeValueAsString(event);
        outboxEventRepository.save(OutboxEvent.builder()
            .aggregateType("INCIDENT")
            .aggregateId(response.id())
            .eventType(eventType)
            .payload(payload)
            .build());
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalized = description.trim();
        return normalized.isEmpty() ? null : normalized;
    }
}
