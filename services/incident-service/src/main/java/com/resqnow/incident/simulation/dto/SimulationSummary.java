package com.resqnow.incident.simulation.dto;

import com.resqnow.incident.simulation.enums.SimulationStatus;

import java.time.Instant;
import java.util.UUID;

public record SimulationSummary(
    UUID id,
    UUID incidentId,
    SimulationStatus status,
    double targetLatitude,
    double targetLongitude,
    int respondersCount,
    double simulatedElapsedSeconds,
    Instant createdAt
) {
}
