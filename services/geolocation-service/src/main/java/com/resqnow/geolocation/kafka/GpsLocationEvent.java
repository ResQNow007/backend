package com.resqnow.geolocation.kafka;

import java.time.Instant;
import java.util.UUID;

/**
 * Événement Kafka représentant un ping GPS envoyé sur le topic "gps-locations".
 */
public record GpsLocationEvent(
    UUID userId,
    double latitude,
    double longitude,
    double accuracy,
    Instant timestamp,
    UUID incidentId
) {
    public GpsLocationEvent(UUID userId, double latitude, double longitude, double accuracy, Instant timestamp) {
        this(userId, latitude, longitude, accuracy, timestamp, null);
    }
}
