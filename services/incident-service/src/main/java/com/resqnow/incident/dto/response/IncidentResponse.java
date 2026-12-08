package com.resqnow.incident.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.enums.RiskLevel;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record IncidentResponse(
    UUID id,
    UUID userId,
    String description,
    double latitude,
    double longitude,
    IncidentStatus status,
    Instant createdAt,
    Instant resolvedAt,
    DispatchStatus dispatchStatus,
    Integer notifiedRespondersCount,
    @JsonInclude(JsonInclude.Include.NON_NULL)
    ResponderStatus myResponderStatus,
    @JsonInclude(JsonInclude.Include.NON_NULL)
    UUID rescueZoneId,
    @JsonInclude(JsonInclude.Include.NON_NULL)
    String rescueZoneName,
    @JsonInclude(JsonInclude.Include.NON_NULL)
    RiskLevel zoneRiskLevel,
    @JsonInclude(JsonInclude.Include.NON_NULL)
    Integer matchedZonesCount,
    @JsonInclude(JsonInclude.Include.NON_NULL)
    List<RescueZoneSummaryDto> matchedRescueZones
) {
    public IncidentResponse(
        UUID id,
        UUID userId,
        String description,
        double latitude,
        double longitude,
        IncidentStatus status,
        Instant createdAt,
        Instant resolvedAt
    ) {
        this(
            id, userId, description, latitude, longitude, status, createdAt, resolvedAt,
            DispatchStatus.PENDING, null, null, null, null, null, null, null
        );
    }

    public IncidentResponse(
        UUID id,
        UUID userId,
        String description,
        double latitude,
        double longitude,
        IncidentStatus status,
        Instant createdAt,
        Instant resolvedAt,
        DispatchStatus dispatchStatus,
        Integer notifiedRespondersCount
    ) {
        this(
            id, userId, description, latitude, longitude, status, createdAt, resolvedAt,
            dispatchStatus, notifiedRespondersCount, null, null, null, null, null, null
        );
    }

    public IncidentResponse(
        UUID id,
        UUID userId,
        String description,
        double latitude,
        double longitude,
        IncidentStatus status,
        Instant createdAt,
        Instant resolvedAt,
        DispatchStatus dispatchStatus,
        Integer notifiedRespondersCount,
        ResponderStatus myResponderStatus
    ) {
        this(
            id, userId, description, latitude, longitude, status, createdAt, resolvedAt,
            dispatchStatus, notifiedRespondersCount, myResponderStatus, null, null, null, null, null
        );
    }

    public IncidentResponse withoutZoneDetails() {
        return new IncidentResponse(
            id, userId, description, latitude, longitude, status, createdAt, resolvedAt,
            dispatchStatus, notifiedRespondersCount, myResponderStatus,
            null, null, null, null, null
        );
    }
}

