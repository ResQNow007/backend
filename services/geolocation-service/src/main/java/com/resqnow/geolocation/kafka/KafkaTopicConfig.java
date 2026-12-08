package com.resqnow.geolocation.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    public static final String TOPIC_GPS_LOCATIONS = "gps-locations";
    public static final String TOPIC_GPS_LOCATIONS_DLT = TOPIC_GPS_LOCATIONS + ".DLT";

    @Value("${app.kafka.topics.notification-events:notifications.events}")
    private String notificationEventsTopic;

    @Value("${app.kafka.topics.dispatch-results:incident-dispatch-results}")
    private String dispatchResultsTopic;

    @Bean
    public NewTopic gpsLocationsTopic() {
        return TopicBuilder.name(TOPIC_GPS_LOCATIONS)
            .partitions(3)
            .replicas(1)
            .build();
    }

    @Bean
    public NewTopic gpsLocationsDltTopic() {
        return TopicBuilder.name(TOPIC_GPS_LOCATIONS_DLT)
            .partitions(1)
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
    public NewTopic dispatchResultsTopicBean() {
        return TopicBuilder.name(dispatchResultsTopic)
            .partitions(3)
            .replicas(1)
            .build();
    }
}
