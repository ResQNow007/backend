package com.resqnow.geolocation.dto.response;

import java.time.Instant;
import java.util.UUID;

public record LocationResponse(
    UUID userId,
    double latitude,
    double longitude,
    double accuracy,
    Instant updatedAt
) {
}
