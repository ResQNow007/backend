package com.resqnow.incident.dto.response;

import com.resqnow.incident.enums.ResponderStatus;

import java.time.Instant;
import java.util.UUID;

public record IncidentResponderResponse(
    UUID responderId,
    ResponderStatus status,
    Instant acceptedAt,
    Instant arrivedAt
) {
}
