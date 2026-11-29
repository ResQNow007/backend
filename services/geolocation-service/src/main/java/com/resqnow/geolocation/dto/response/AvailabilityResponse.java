package com.resqnow.geolocation.dto.response;

import java.time.Instant;
import java.util.UUID;

public record AvailabilityResponse(
    UUID responderId,
    boolean available,
    Instant updatedAt
) {
}
