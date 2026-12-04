package com.resqnow.incident.simulation.dto;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record SimulatedResponderDto(
    UUID id,
    String label,
    String status,
    double latitude,
    double longitude,
    Double headingDeg,
    double progress,
    double speedKmh,
    double routeLengthMeters,
    double remainingMeters,
    double distanceToTargetMeters,
    double traveledMeters,
    /** Temps simulé restant avant l'arrivée (null si déjà arrivé). */
    Double etaSeconds,
    Integer arrivalRank,
    Double arrivedAfterSeconds,
    JsonNode route,
    JsonNode traveledPath
) {
}
