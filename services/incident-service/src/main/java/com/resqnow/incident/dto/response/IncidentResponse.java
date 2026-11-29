package com.resqnow.incident.dto.response;

import com.resqnow.incident.enums.IncidentStatus;

import java.time.Instant;
import java.util.UUID;

public record IncidentResponse(
    UUID id,
    UUID userId,
    String description,
    double latitude,
    double longitude,
    IncidentStatus status,
    Instant createdAt,
    Instant resolvedAt
) {
}
