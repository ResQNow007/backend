package com.resqnow.incident.dto.response;

import java.time.Instant;

public record PositionDto(
    double latitude,
    double longitude,
    Double accuracy,
    Instant recordedAt
) {
}
