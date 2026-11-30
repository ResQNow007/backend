package com.resqnow.geolocation.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Producteur Kafka pour les positions GPS (topic "gps-locations").
 * Partitionné par userId afin de garantir l'ordre chronologique des traces par utilisateur.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GpsLocationProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public void sendLocationUpdate(GpsLocationEvent event) {
        kafkaTemplate.send(KafkaTopicConfig.TOPIC_GPS_LOCATIONS, event.userId().toString(), event);
        log.debug("Published GPS location event for user {}", event.userId());
    }
}
