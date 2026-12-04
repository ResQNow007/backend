package com.resqnow.incident.simulation.dto;

import com.resqnow.incident.simulation.enums.SimulationStatus;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SimulationResponse(
    UUID id,
    UUID incidentId,
    SimulationStatus status,
    double targetLatitude,
    double targetLongitude,
    int respondersCount,
    double spawnRadiusMeters,
    double speedKmh,
    double timeScale,
    double approachRadiusMeters,
    double arrivalRadiusMeters,
    double simulatedElapsedSeconds,
    long enRouteCount,
    long approachingCount,
    long arrivedCount,
    Instant createdAt,
    Instant completedAt,
    JsonNode approachPerimeter,
    JsonNode spawnZone,
    List<SimulatedResponderDto> responders
) {
}
