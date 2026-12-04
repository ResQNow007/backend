package com.resqnow.geolocation.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.UUID;

public record LocationUpdateRequest(
    @NotNull(message = "Latitude is required")
    @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
    @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
    Double latitude,

    @NotNull(message = "Longitude is required")
    @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
    @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
    Double longitude,

    @NotNull(message = "Accuracy is required")
    @PositiveOrZero(message = "Accuracy must be zero or positive")
    Double accuracy,

    UUID incidentId
) {
    public LocationUpdateRequest(Double latitude, Double longitude, Double accuracy) {
        this(latitude, longitude, accuracy, null);
    }
}
