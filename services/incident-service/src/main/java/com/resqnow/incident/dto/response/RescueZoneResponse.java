package com.resqnow.incident.dto.response;

import com.resqnow.incident.enums.RiskLevel;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record RescueZoneResponse(
    UUID id,
    String name,
    RiskLevel riskLevel,
    String description,
    boolean active,
    Instant createdAt,
    Instant updatedAt,
    UUID createdBy,
    JsonNode geometry
) {
}
