package com.resqnow.geolocation.dto.response;

import java.util.UUID;

public record NearbyResponderResponse(
    UUID responderId,
    double distanceMeters,
    Double latitude,
    Double longitude
) {
}
