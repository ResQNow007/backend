package com.resqnow.geolocation.dto.response;

import java.util.List;

public record NearbyRespondersResponse(
    double radiusKm,
    List<NearbyResponderResponse> responders
) {
}
