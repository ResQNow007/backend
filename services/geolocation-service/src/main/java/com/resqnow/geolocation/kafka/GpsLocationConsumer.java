package com.resqnow.geolocation.kafka;

import com.resqnow.geolocation.entity.UserLocation;
import com.resqnow.geolocation.mapper.LocationMapper;
import com.resqnow.geolocation.repository.UserLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Consommateur Kafka en batch pour le topic "gps-locations".
 * Met à jour les positions dans PostGIS sans saturer la base de données (Slide 104).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GpsLocationConsumer {

    private final UserLocationRepository locationRepository;

    @Transactional
    @KafkaListener(
        topics = KafkaTopicConfig.TOPIC_GPS_LOCATIONS,
        groupId = "geolocation-service-group"
    )
    public void consumeLocations(List<GpsLocationEvent> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        log.debug("Consuming batch of {} GPS location events", events.size());

        for (GpsLocationEvent event : events) {
            UserLocation location = locationRepository.findById(event.userId())
                .orElseGet(() -> UserLocation.builder().userId(event.userId()).build());
            location.setLocation(LocationMapper.toPoint(event.latitude(), event.longitude()));
            location.setAccuracy(event.accuracy());
            location.setUpdatedAt(event.timestamp());
            locationRepository.save(location);
        }
    }
}
