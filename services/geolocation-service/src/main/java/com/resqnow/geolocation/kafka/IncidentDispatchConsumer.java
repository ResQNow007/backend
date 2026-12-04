package com.resqnow.geolocation.kafka;

import com.resqnow.geolocation.service.IncidentDispatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class IncidentDispatchConsumer {

    private final ObjectMapper objectMapper;
    private final IncidentDispatchService dispatchService;

    @KafkaListener(
        topics = "${app.kafka.topics.incident-events:incident-events}",
        groupId = "geolocation-dispatch-group",
        containerFactory = "stringKafkaListenerContainerFactory"
    )
    public void consumeIncidentEvent(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return;
        }

        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            // OutboxRelay serializes IncidentEvent(type, incident), or payload may itself be a JSON string if double-encoded
            if (root.isString()) {
                root = objectMapper.readTree(root.asString());
            }

            String type = root.path("type").asString("");
            if (!"INCIDENT_CREATED".equalsIgnoreCase(type)) {
                return;
            }

            JsonNode incidentNode = root.path("incident");
            if (incidentNode.isMissingNode() || incidentNode.isNull()) {
                return;
            }

            UUID incidentId = UUID.fromString(incidentNode.path("id").asString());
            String userIdStr = incidentNode.path("userId").asString("");
            UUID creatorUserId = userIdStr.isBlank() ? null : UUID.fromString(userIdStr);
            String description = incidentNode.path("description").isNull()
                ? null
                : incidentNode.path("description").asString(null);
            double latitude = incidentNode.path("latitude").asDouble();
            double longitude = incidentNode.path("longitude").asDouble();

            dispatchService.dispatchForIncident(incidentId, creatorUserId, description, latitude, longitude);
        } catch (Exception ex) {
            log.warn("Failed to process incident event for dispatch: {}", ex.getMessage());
        }
    }
}
