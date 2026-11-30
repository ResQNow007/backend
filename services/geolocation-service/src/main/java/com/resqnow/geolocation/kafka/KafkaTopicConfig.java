package com.resqnow.geolocation.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Configuration Kafka pour geolocation-service.
 * Crée le topic "gps-locations" pour l'ingestion continue des positions GPS (Slide 104).
 */
@Configuration
public class KafkaTopicConfig {

    public static final String TOPIC_GPS_LOCATIONS = "gps-locations";

    @Bean
    public NewTopic gpsLocationsTopic() {
        return TopicBuilder.name(TOPIC_GPS_LOCATIONS)
            .partitions(3)
            .replicas(1)
            .build();
    }
}
