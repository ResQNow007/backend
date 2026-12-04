package com.resqnow.incident.dto.response;

import com.resqnow.incident.enums.ResponderStatus;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record ResponderTrackingDto(
    UUID responderId,
    UUID missionId,
    ResponderStatus status,
    PositionDto position,
    Double distanceDirectMeters,
    JsonNode routeGeoJson,
    Double routeLengthMeters,
    long sequence
) {
}
