package com.resqnow.incident.kafka;

import com.resqnow.incident.dto.response.PositionDto;
import com.resqnow.incident.dto.response.ResponderTrackingDto;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.entity.ResponderMission;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.realtime.RealtimeWebSocketHandler;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import com.resqnow.incident.repository.ResponderMissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class MissionGpsConsumer {

    private final ObjectMapper objectMapper;
    private final ResponderMissionRepository missionRepository;
    private final IncidentResponderRepository responderRepository;
    private final IncidentRepository incidentRepository;
    private final RealtimeWebSocketHandler webSocketHandler;

    @Transactional
    @KafkaListener(
        topics = "${app.kafka.topics.gps-locations:gps-locations}",
        groupId = "incident-service-gps-group"
    )
    public void consumeGpsLocation(String rawPayload) {
        GpsLocationMessage event;
        try {
            event = objectMapper.readValue(rawPayload, GpsLocationMessage.class);
        } catch (Exception ex) {
            log.warn("Ignoring malformed GPS location payload: {}", ex.getMessage());
            return;
        }

        if (event == null || event.userId() == null || event.timestamp() == null) {
            return;
        }
        if (event.latitude() < -90.0 || event.latitude() > 90.0
            || event.longitude() < -180.0 || event.longitude() > 180.0) {
            return;
        }

        List<ResponderMission> missions;
        if (event.incidentId() != null) {
            missions = missionRepository
                .findByResponderIdAndIncidentIdAndCompletedAtIsNull(event.userId(), event.incidentId())
                .map(List::of)
                .orElse(List.of());
        } else {
            missions = missionRepository.findByResponderIdAndCompletedAtIsNull(event.userId());
        }

        for (ResponderMission mission : missions) {
            processMissionUpdate(mission, event);
        }
    }

    private void processMissionUpdate(ResponderMission mission, GpsLocationMessage event) {
        if (mission.getCompletedAt() != null) {
            return;
        }

        Incident incident = incidentRepository.findById(mission.getIncidentId()).orElse(null);
        if (incident == null || incident.getStatus() != IncidentStatus.IN_PROGRESS) {
            return;
        }

        IncidentResponder responder = responderRepository
            .findByIncidentIdAndResponderId(mission.getIncidentId(), mission.getResponderId())
            .orElse(null);
        if (responder == null || responder.getStatus() == ResponderStatus.WITHDRAWN) {
            return;
        }

        // Ignore duplicate or out-of-order GPS timestamps
        if (mission.getLastRecordedAt() != null && !event.timestamp().isAfter(mission.getLastRecordedAt())) {
            return;
        }

        long nextSeq = mission.getSequence() + 1;
        mission.setLastLatitude(event.latitude());
        mission.setLastLongitude(event.longitude());
        mission.setLastAccuracy(event.accuracy());
        mission.setLastRecordedAt(event.timestamp());
        mission.setSequence(nextSeq);
        missionRepository.save(mission);

        missionRepository.appendPointToRoute(mission.getId(), event.latitude(), event.longitude());

        Double distanceDirectMeters = incidentRepository.computeDistanceMeters(
            incident.getId(), event.latitude(), event.longitude()
        );
        Double routeLengthMeters = missionRepository.getRouteLengthMeters(mission.getId());
        String routeGeoJsonStr = missionRepository.getRouteGeoJson(mission.getId());
        JsonNode routeGeoJson = null;
        if (routeGeoJsonStr != null && !routeGeoJsonStr.isBlank()) {
            try {
                routeGeoJson = objectMapper.readTree(routeGeoJsonStr);
            } catch (Exception ignored) {
            }
        }

        ResponderTrackingDto trackingDto = new ResponderTrackingDto(
            mission.getResponderId(),
            mission.getId(),
            responder.getStatus(),
            new PositionDto(event.latitude(), event.longitude(), event.accuracy(), event.timestamp()),
            distanceDirectMeters,
            routeGeoJson,
            routeLengthMeters,
            nextSeq
        );

        webSocketHandler.broadcastResponderLocationUpdated(incident.getId(), trackingDto);
    }

    public record GpsLocationMessage(
        UUID userId,
        double latitude,
        double longitude,
        double accuracy,
        Instant timestamp,
        UUID incidentId
    ) {
    }
}
