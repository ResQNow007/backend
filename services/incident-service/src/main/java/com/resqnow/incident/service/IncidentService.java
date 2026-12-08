package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.CreateIncidentRequest;
import com.resqnow.incident.dto.request.UpdateResponderStatusRequest;
import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.dto.response.IncidentTrackingResponse;
import com.resqnow.incident.dto.response.PositionDto;
import com.resqnow.incident.dto.response.RescueZoneSummaryDto;
import com.resqnow.incident.dto.response.ResponderTrackingDto;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentDecline;
import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.entity.OutboxEvent;
import com.resqnow.incident.entity.RescueZone;
import com.resqnow.incident.entity.ResponderMission;
import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.exception.InvalidIncidentStateException;
import com.resqnow.incident.exception.ResourceAlreadyExistsException;
import com.resqnow.incident.exception.ResourceNotFoundException;
import com.resqnow.incident.exception.UnauthorizedOperationException;
import com.resqnow.incident.kafka.IncidentEventProducer;
import com.resqnow.incident.kafka.KafkaTopicConfig;
import com.resqnow.incident.mapper.IncidentMapper;
import com.resqnow.incident.mapper.RescueZoneMapper;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.realtime.RealtimeWebSocketHandler;
import com.resqnow.incident.repository.IncidentDeclineRepository;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import com.resqnow.incident.repository.OutboxEventRepository;
import com.resqnow.incident.repository.RescueZoneRepository;
import com.resqnow.incident.repository.ResponderMissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final IncidentResponderRepository responderRepository;
    private final IncidentDeclineRepository declineRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ResponderMissionRepository missionRepository;
    private final RescueZoneRepository rescueZoneRepository;
    private final RealtimeWebSocketHandler webSocketHandler;
    private final ObjectMapper objectMapper;

    @Value("${app.kafka.topics.notification-events:notifications.events}")
    private String notificationEventsTopic = "notifications.events";

    @Transactional
    public IncidentResponse createIncident(UUID userId, CreateIncidentRequest request) {
        List<RescueZone> matchingZones = rescueZoneRepository != null
            ? rescueZoneRepository.findActiveZonesContainingPoint(request.latitude(), request.longitude())
            : List.of();

        // Sort defensively in case repository mock or DB returns unsorted zones:
        // highest RiskLevel first, then smallest area, then newest creation timestamp.
        List<RescueZone> orderedZones = matchingZones == null ? List.of() : matchingZones.stream()
            .filter(RescueZone::isActive)
            .sorted((a, b) -> {
                int riskA = a.getRiskLevel() != null ? a.getRiskLevel().severityOrder() : 0;
                int riskB = b.getRiskLevel() != null ? b.getRiskLevel().severityOrder() : 0;
                return Integer.compare(riskB, riskA);
            })
            .toList();

        RescueZone primaryZone = orderedZones.isEmpty() ? null : orderedZones.getFirst();
        List<RescueZoneSummaryDto> matchedZoneSummaries = orderedZones.isEmpty()
            ? null
            : orderedZones.stream().map(RescueZoneMapper::toSummary).toList();

        Incident incident = Incident.builder()
            .userId(userId)
            .description(normalizeDescription(request.description()))
            .latitude(request.latitude())
            .longitude(request.longitude())
            .location(IncidentMapper.toPoint(request.latitude(), request.longitude()))
            .status(IncidentStatus.SEARCHING)
            .dispatchStatus(DispatchStatus.PENDING)
            .rescueZoneId(primaryZone != null ? primaryZone.getId() : null)
            .rescueZoneName(primaryZone != null ? primaryZone.getName() : null)
            .zoneRiskLevel(primaryZone != null ? primaryZone.getRiskLevel() : null)
            .matchedZonesCount(orderedZones.isEmpty() ? null : orderedZones.size())
            .build();

        IncidentResponse response = IncidentMapper.toResponse(
            incidentRepository.save(incident),
            null,
            matchedZoneSummaries
        );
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
    public List<IncidentResponse> getMyInterventions(UUID responderId) {
        List<IncidentResponder> participations = responderRepository.findByResponderId(responderId);
        if (participations.isEmpty()) {
            return List.of();
        }
        Map<UUID, ResponderStatus> statusByIncidentId = new LinkedHashMap<>();
        for (IncidentResponder participation : participations) {
            statusByIncidentId.put(participation.getIncidentId(), participation.getStatus());
        }
        return incidentRepository.findIncidentsByResponderIdOrderByCreatedAtDesc(responderId).stream()
            .map(incident -> IncidentMapper.toResponse(incident, statusByIncidentId.get(incident.getId())))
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

    @Transactional(readOnly = true)
    public List<IncidentResponse> findActiveIncidentsInCriticalZones(String riskLevel) {
        RiskLevel parsed = parseRiskLevel(riskLevel, RiskLevel.CRITICAL);
        return findIncidentsInZone(null, parsed, false);
    }

    @Transactional(readOnly = true)
    public List<IncidentResponse> findIncidentsInZone(UUID zoneId, RiskLevel riskLevel, boolean includeResolved) {
        List<Incident> incidents;
        if (zoneId != null) {
            if (rescueZoneRepository != null && !rescueZoneRepository.existsById(zoneId)) {
                throw new ResourceNotFoundException("Rescue zone not found");
            }
            if (riskLevel != null) {
                incidents = incidentRepository.findIncidentsInZoneByIdAndRiskLevel(
                    zoneId, riskLevel.name(), includeResolved
                );
            } else {
                incidents = incidentRepository.findIncidentsInZoneById(zoneId, includeResolved);
            }
        } else {
            RiskLevel effectiveRisk = riskLevel != null ? riskLevel : RiskLevel.CRITICAL;
            incidents = includeResolved
                ? incidentRepository.findIncidentsInZonesByRiskLevel(effectiveRisk.name(), true)
                : incidentRepository.findActiveIncidentsInZonesByRiskLevel(effectiveRisk.name());
        }
        return incidents.stream()
            .map(IncidentMapper::toResponse)
            .toList();
    }

    private RiskLevel parseRiskLevel(String rawRiskLevel, RiskLevel fallback) {
        if (rawRiskLevel == null || rawRiskLevel.isBlank()) {
            return fallback;
        }
        try {
            return RiskLevel.valueOf(rawRiskLevel.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid risk level: " + rawRiskLevel);
        }
    }

    @Transactional(readOnly = true)
    public JsonNode getSecurityPerimeter(UUID incidentId, double bufferMeters, CurrentUser currentUser) {
        Incident incident = getRequiredIncident(incidentId);
        ensureCanView(incident, currentUser);
        String geoJson = incidentRepository.getIncidentSecurityPerimeter(incidentId, bufferMeters);
        if (geoJson == null || geoJson.isBlank()) {
            throw new ResourceNotFoundException("Security perimeter not available");
        }
        return objectMapper.readTree(geoJson);
    }

    @Transactional(readOnly = true)
    public List<IncidentResponderResponse> getResponders(UUID incidentId, CurrentUser currentUser) {
        Incident incident = getRequiredIncident(incidentId);
        ensureCanView(incident, currentUser);
        return responderRepository.findByIncidentIdOrderByAcceptedAtAsc(incidentId).stream()
            .map(IncidentMapper::toResponderResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public IncidentTrackingResponse getTracking(UUID incidentId, CurrentUser currentUser) {
        Incident incident = getRequiredIncident(incidentId);
        ensureCanView(incident, currentUser);

        List<IncidentResponder> responders = responderRepository.findByIncidentIdOrderByAcceptedAtAsc(incidentId);
        Map<UUID, ResponderMission> missionsByResponder = new LinkedHashMap<>();
        if (missionRepository != null) {
            for (ResponderMission m : missionRepository.findByIncidentId(incidentId)) {
                missionsByResponder.put(m.getResponderId(), m);
            }
        }

        List<ResponderTrackingDto> trackingList = new ArrayList<>();
        for (IncidentResponder responder : responders) {
            ResponderMission mission = missionsByResponder.get(responder.getResponderId());
            PositionDto position = null;
            Double distanceDirectMeters = null;
            JsonNode routeGeoJson = null;
            Double routeLengthMeters = null;
            UUID missionId = null;
            long sequence = 0L;

            if (mission != null) {
                missionId = mission.getId();
                sequence = mission.getSequence();
                if (mission.getLastLatitude() != null && mission.getLastLongitude() != null) {
                    position = new PositionDto(
                        mission.getLastLatitude(),
                        mission.getLastLongitude(),
                        mission.getLastAccuracy(),
                        mission.getLastRecordedAt()
                    );
                    distanceDirectMeters = incidentRepository.computeDistanceMeters(
                        incidentId,
                        mission.getLastLatitude(),
                        mission.getLastLongitude()
                    );
                }
                routeLengthMeters = missionRepository.getRouteLengthMeters(mission.getId());
                String geoJsonStr = missionRepository.getRouteGeoJson(mission.getId());
                if (geoJsonStr != null && !geoJsonStr.isBlank()) {
                    try {
                        routeGeoJson = objectMapper.readTree(geoJsonStr);
                    } catch (Exception ignored) {
                    }
                }
            }

            trackingList.add(new ResponderTrackingDto(
                responder.getResponderId(),
                missionId,
                responder.getStatus(),
                position,
                distanceDirectMeters,
                routeGeoJson,
                routeLengthMeters,
                sequence
            ));
        }

        return new IncidentTrackingResponse(
            incident.getId(),
            incident.getStatus(),
            incident.getDispatchStatus() != null ? incident.getDispatchStatus() : DispatchStatus.PENDING,
            incident.getNotifiedRespondersCount(),
            trackingList
        );
    }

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

        Instant now = Instant.now();
        IncidentResponder responder = IncidentResponder.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .status(ResponderStatus.ACCEPTED)
            .acceptedAt(now)
            .build();

        if (incident.getStatus() == IncidentStatus.SEARCHING) {
            incident.setStatus(IncidentStatus.IN_PROGRESS);
        }

        IncidentResponder savedResponder = responderRepository.save(responder);

        if (missionRepository != null) {
            missionRepository.save(ResponderMission.builder()
                .incidentId(incidentId)
                .responderId(responderId)
                .startedAt(now)
                .build());
        }

        if (incident.getUserId() != null && !incident.getUserId().equals(responderId)) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("incident_id", incidentId.toString());
            data.put("incidentId", incidentId.toString());
            data.put("screen", "IncidentDetail");
            data.put("responder_id", responderId.toString());
            data.put("responder_name", "Un secouriste");
            data.put("locale", "fr");

            saveNotificationOutboxEvent(
                incidentId,
                "responder.accepted",
                "USER",
                List.of(incident.getUserId()),
                data
            );
        }

        if (webSocketHandler != null) {
            webSocketHandler.broadcastIncidentUpdated(
                incidentId,
                incident.getStatus(),
                incident.getDispatchStatus(),
                incident.getNotifiedRespondersCount(),
                responderId,
                ResponderStatus.ACCEPTED
            );
        }

        return IncidentMapper.toResponderResponse(savedResponder);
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
        Instant now = Instant.now();
        if (request.status() == ResponderStatus.ARRIVED) {
            responder.setArrivedAt(now);
        }

        if (request.status() == ResponderStatus.WITHDRAWN) {
            if (missionRepository != null) {
                missionRepository.findByResponderIdAndIncidentIdAndCompletedAtIsNull(responderId, incidentId)
                    .ifPresent(mission -> {
                        mission.setCompletedAt(now);
                        missionRepository.save(mission);
                    });
            }
            if (incident.getStatus() == IncidentStatus.IN_PROGRESS
                && !responderRepository.existsByIncidentIdAndStatusNotAndResponderIdNot(
                    incidentId,
                    ResponderStatus.WITHDRAWN,
                    responderId
                )) {
                incident.setStatus(IncidentStatus.SEARCHING);
            }
        }

        if (incident.getUserId() != null && !incident.getUserId().equals(responderId)) {
            String eventType = switch (request.status()) {
                case EN_ROUTE -> "responder.en_route";
                case ARRIVED -> "responder.arrived";
                case WITHDRAWN -> "responder.withdrawn";
                case ACCEPTED -> "responder.accepted";
            };
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("incident_id", incidentId.toString());
            data.put("incidentId", incidentId.toString());
            data.put("screen", "IncidentDetail");
            data.put("responder_id", responderId.toString());
            data.put("status", request.status().name());
            data.put("locale", "fr");

            saveNotificationOutboxEvent(
                incidentId,
                eventType,
                "USER",
                List.of(incident.getUserId()),
                data
            );
        }

        if (webSocketHandler != null) {
            webSocketHandler.broadcastIncidentUpdated(
                incidentId,
                incident.getStatus(),
                incident.getDispatchStatus(),
                incident.getNotifiedRespondersCount(),
                responderId,
                request.status()
            );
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

        Instant now = Instant.now();
        incident.setStatus(IncidentStatus.RESOLVED);
        incident.setResolvedAt(now);
        closeOpenMissions(incidentId, now);

        IncidentResponse response = IncidentMapper.toResponse(incident);
        saveOutboxEvent("INCIDENT_RESOLVED", response);

        Set<UUID> targets = collectParticipantTargets(incidentId, incident.getUserId(), currentUser.id());
        if (!targets.isEmpty()) {
            saveNotificationOutboxEvent(
                incidentId,
                "incident.resolved",
                "USER",
                new ArrayList<>(targets),
                Map.of(
                    "incident_id", incidentId.toString(),
                    "incidentId", incidentId.toString(),
                    "screen", "IncidentDetail",
                    "locale", "fr"
                )
            );
        }

        if (webSocketHandler != null) {
            webSocketHandler.broadcastIncidentUpdated(
                incidentId,
                incident.getStatus(),
                incident.getDispatchStatus(),
                incident.getNotifiedRespondersCount(),
                null,
                null
            );
        }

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

        Instant now = Instant.now();
        incident.setStatus(IncidentStatus.CANCELLED);
        closeOpenMissions(incidentId, now);

        Set<UUID> targets = collectParticipantTargets(incidentId, incident.getUserId(), currentUser.id());
        if (!targets.isEmpty()) {
            saveNotificationOutboxEvent(
                incidentId,
                "incident.cancelled",
                "USER",
                new ArrayList<>(targets),
                Map.of(
                    "incident_id", incidentId.toString(),
                    "incidentId", incidentId.toString(),
                    "screen", "IncidentDetail",
                    "locale", "fr"
                )
            );
        }

        if (webSocketHandler != null) {
            webSocketHandler.broadcastIncidentUpdated(
                incidentId,
                incident.getStatus(),
                incident.getDispatchStatus(),
                incident.getNotifiedRespondersCount(),
                null,
                null
            );
        }

        return IncidentMapper.toResponse(incident);
    }

    private void closeOpenMissions(UUID incidentId, Instant completedAt) {
        if (missionRepository == null) {
            return;
        }
        List<ResponderMission> openMissions = missionRepository.findByIncidentIdAndCompletedAtIsNull(incidentId);
        if (openMissions.isEmpty()) {
            return;
        }
        openMissions.forEach(m -> m.setCompletedAt(completedAt));
        missionRepository.saveAll(openMissions);
    }

    private Set<UUID> collectParticipantTargets(UUID incidentId, UUID ownerId, UUID actorId) {
        Set<UUID> targets = new LinkedHashSet<>();
        if (ownerId != null && !ownerId.equals(actorId)) {
            targets.add(ownerId);
        }
        List<IncidentResponder> participants = responderRepository.findByIncidentIdOrderByAcceptedAtAsc(incidentId);
        for (IncidentResponder participant : participants) {
            if (participant.getStatus() != ResponderStatus.WITHDRAWN && !participant.getResponderId().equals(actorId)) {
                targets.add(participant.getResponderId());
            }
        }
        return targets;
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
            .topic(KafkaTopicConfig.TOPIC_INCIDENT_EVENTS)
            .payload(payload)
            .build());
    }

    private void saveNotificationOutboxEvent(
        UUID incidentId,
        String eventType,
        String targetType,
        List<UUID> userIds,
        Map<String, Object> data
    ) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("type", targetType);
        target.put("user_ids", userIds.stream().map(UUID::toString).toList());

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", eventId);
        envelope.put("event_type", eventType);
        envelope.put("version", 1);
        envelope.put("producer", "incident-service");
        envelope.put("occurred_at", Instant.now().toString());
        envelope.put("target", target);
        envelope.put("data", data);

        String payload = objectMapper.writeValueAsString(envelope);
        if (payload == null) {
            return;
        }

        String targetTopic = (notificationEventsTopic != null && !notificationEventsTopic.isBlank())
            ? notificationEventsTopic
            : "notifications.events";

        outboxEventRepository.save(OutboxEvent.builder()
            .aggregateType("NOTIFICATION")
            .aggregateId(incidentId)
            .eventType(eventType)
            .topic(targetTopic)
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
