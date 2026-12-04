package com.resqnow.incident.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    public static final String TOPIC_INCIDENT_EVENTS = "incident-events";
    public static final String TOPIC_GPS_LOCATIONS = "gps-locations";
    public static final String TOPIC_DISPATCH_RESULTS = "incident-dispatch-results";

    @Value("${app.kafka.topics.notification-events:notifications.events}")
    private String notificationEventsTopic;

    @Bean
    public NewTopic incidentEventsTopic() {
        return TopicBuilder.name(TOPIC_INCIDENT_EVENTS)
            .partitions(3)
            .replicas(1)
            .build();
    }

    @Bean
    public NewTopic notificationEventsTopicBean() {
        return TopicBuilder.name(notificationEventsTopic)
            .partitions(3)
            .replicas(1)
            .build();
    }

    @Bean
    public NewTopic dispatchResultsTopic() {
        return TopicBuilder.name(TOPIC_DISPATCH_RESULTS)
            .partitions(3)
            .replicas(1)
            .build();
    }
}
