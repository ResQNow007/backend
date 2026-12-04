package com.resqnow.incident.dto.request;

import com.resqnow.incident.enums.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record CreateRescueZoneRequest(
    @NotBlank(message = "Zone name is required")
    @Size(max = 100, message = "Zone name must not exceed 100 characters")
    String name,

    @NotNull(message = "Risk level is required")
    RiskLevel riskLevel,

    @Size(max = 2_000, message = "Description must not exceed 2000 characters")
    String description,

    @NotNull(message = "GeoJSON polygon geometry is required")
    JsonNode geometry
) {
}
