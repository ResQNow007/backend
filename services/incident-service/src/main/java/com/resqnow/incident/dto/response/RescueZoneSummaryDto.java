package com.resqnow.incident.dto.response;

import com.resqnow.incident.enums.RiskLevel;

import java.util.UUID;

public record RescueZoneSummaryDto(
    UUID id,
    String name,
    RiskLevel riskLevel
) {
}
