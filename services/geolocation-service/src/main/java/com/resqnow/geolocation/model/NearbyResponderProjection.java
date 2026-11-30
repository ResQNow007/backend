package com.resqnow.geolocation.model;

import java.util.UUID;

public interface NearbyResponderProjection {

    UUID getResponderId();

    Double getDistanceMeters();

    Double getLatitude();

    Double getLongitude();
}
