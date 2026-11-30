package com.resqnow.incident.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Configuration Kafka pour incident-service.
 * Crée les topics nécessaires au pipeline temps réel (Slide 104 du cours).
 */
@Configuration
public class KafkaTopicConfig {

    public static final String TOPIC_INCIDENT_EVENTS = "incident-events";

    @Bean
    public NewTopic incidentEventsTopic() {
        return TopicBuilder.name(TOPIC_INCIDENT_EVENTS)
            .partitions(3)
            .replicas(1)
            .build();
    }
}
