package com.resqnow.geolocation.service;

import com.resqnow.geolocation.dto.response.NearbyResponderResponse;
import com.resqnow.geolocation.dto.response.NearbyRespondersResponse;
import com.resqnow.geolocation.entity.DispatchedIncident;
import com.resqnow.geolocation.repository.DispatchedIncidentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class IncidentDispatchService {

    private final GeolocationService geolocationService;
    private final DispatchedIncidentRepository dispatchedIncidentRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${app.kafka.topics.notification-events:notifications.events}")
    private String notificationEventsTopic = "notifications.events";

    @Value("${app.kafka.topics.dispatch-results:incident-dispatch-results}")
    private String dispatchResultsTopic = "incident-dispatch-results";

    @Transactional
    public void dispatchForIncident(
        UUID incidentId,
        UUID creatorUserId,
        String description,
        double latitude,
        double longitude
    ) {
        if (incidentId == null) {
            return;
        }
        if (dispatchedIncidentRepository.existsById(incidentId)) {
            log.debug("Incident {} already dispatched; skipping duplicate event", incidentId);
            return;
        }

        NearbyRespondersResponse searchResult = geolocationService.findRespondersWithProgressiveRadiusExcluding(
            latitude,
            longitude,
            creatorUserId
        );

        List<UUID> responderIds = searchResult.responders().stream()
            .map(NearbyResponderResponse::responderId)
            .toList();

        boolean found = !responderIds.isEmpty();
        String dispatchStatus = found ? "DISPATCHED" : "NO_RESPONDERS_FOUND";
        int matchedRadiusKm = (int) Math.round(searchResult.radiusKm());

        dispatchedIncidentRepository.save(DispatchedIncident.builder()
            .incidentId(incidentId)
            .status(dispatchStatus)
            .matchedRadiusKm(matchedRadiusKm)
            .notifiedCount(responderIds.size())
            .dispatchedAt(Instant.now())
            .build());

        if (found) {
            Map<String, Object> target = new LinkedHashMap<>();
            target.put("type", "RESPONDER");
            target.put("responder_ids", responderIds.stream().map(UUID::toString).toList());

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("incident_id", incidentId.toString());
            data.put("incidentId", incidentId.toString());
            data.put("screen", "IncidentDetail");
            data.put("description", description != null && !description.isBlank() ? description : "Urgence SOS");
            data.put("radius_km", matchedRadiusKm);
            data.put("latitude", latitude);
            data.put("longitude", longitude);
            data.put("locale", "fr");

            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("event_id", "dispatch-" + incidentId);
            envelope.put("event_type", "incident.nearby");
            envelope.put("version", 1);
            envelope.put("producer", "geolocation-service");
            envelope.put("occurred_at", Instant.now().toString());
            envelope.put("target", target);
            envelope.put("data", data);

            kafkaTemplate.send(
                notificationEventsTopic != null ? notificationEventsTopic : "notifications.events",
                incidentId.toString(),
                envelope
            );
            log.info("Dispatched incident {} to {} responders within {} km",
                incidentId, responderIds.size(), matchedRadiusKm);
        } else {
            log.info("No available responders found for incident {} within {} km",
                incidentId, matchedRadiusKm);
        }

        Map<String, Object> dispatchResult = new LinkedHashMap<>();
        dispatchResult.put("incidentId", incidentId.toString());
        dispatchResult.put("status", dispatchStatus);
        dispatchResult.put("matchedRadiusKm", matchedRadiusKm);
        dispatchResult.put("notifiedCount", responderIds.size());

        kafkaTemplate.send(
            dispatchResultsTopic != null ? dispatchResultsTopic : "incident-dispatch-results",
            incidentId.toString(),
            dispatchResult
        );
    }
}
