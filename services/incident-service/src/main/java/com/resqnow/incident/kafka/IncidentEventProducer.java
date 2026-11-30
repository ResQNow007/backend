package com.resqnow.incident.kafka;

import com.resqnow.incident.dto.response.IncidentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Producteur Kafka pour les événements d'incidents.
 * Publie sur le topic "incident-events" les événements de cycle de vie
 * (création, résolution) afin que les autres microservices (geolocation-service,
 * notification-service) puissent réagir en temps réel.
 *
 * Architecture cible (Slide 104) :
 * Incident créé → Kafka (incident-events) → Geolocation (dispatch secouristes)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IncidentEventProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public void sendIncidentCreated(IncidentResponse incident) {
        var event = new IncidentEvent("INCIDENT_CREATED", incident);
        kafkaTemplate.send(KafkaTopicConfig.TOPIC_INCIDENT_EVENTS, incident.id().toString(), event);
        log.info("Published INCIDENT_CREATED event for incident {}", incident.id());
    }

    public void sendIncidentResolved(IncidentResponse incident) {
        var event = new IncidentEvent("INCIDENT_RESOLVED", incident);
        kafkaTemplate.send(KafkaTopicConfig.TOPIC_INCIDENT_EVENTS, incident.id().toString(), event);
        log.info("Published INCIDENT_RESOLVED event for incident {}", incident.id());
    }

    public record IncidentEvent(String type, IncidentResponse incident) {
    }
}
