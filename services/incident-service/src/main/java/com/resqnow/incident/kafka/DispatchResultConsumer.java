package com.resqnow.incident.kafka;

import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.realtime.RealtimeWebSocketHandler;
import com.resqnow.incident.repository.IncidentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class DispatchResultConsumer {

    private final ObjectMapper objectMapper;
    private final IncidentRepository incidentRepository;
    private final RealtimeWebSocketHandler webSocketHandler;

    @Transactional
    @KafkaListener(
        topics = "${app.kafka.topics.dispatch-results:incident-dispatch-results}",
        groupId = "incident-service-dispatch-group"
    )
    public void consumeDispatchResult(String rawPayload) {
        DispatchResultMessage msg;
        try {
            msg = objectMapper.readValue(rawPayload, DispatchResultMessage.class);
        } catch (Exception ex) {
            log.warn("Ignoring malformed dispatch result payload: {}", ex.getMessage());
            return;
        }

        if (msg == null || msg.incidentId() == null || msg.status() == null) {
            return;
        }

        Incident incident = incidentRepository.findById(msg.incidentId()).orElse(null);
        if (incident == null) {
            return;
        }

        incident.setDispatchStatus(msg.status());
        incident.setNotifiedRespondersCount(msg.notifiedCount());
        incidentRepository.save(incident);

        webSocketHandler.broadcastIncidentUpdated(
            incident.getId(),
            incident.getStatus(),
            incident.getDispatchStatus(),
            incident.getNotifiedRespondersCount(),
            null,
            null
        );
    }

    public record DispatchResultMessage(
        UUID incidentId,
        DispatchStatus status,
        Integer matchedRadiusKm,
        Integer notifiedCount
    ) {
    }
}
