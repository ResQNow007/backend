package com.resqnow.geolocation.config;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "geolocation.dispatch")
public record DispatchProperties(
    @NotNull Duration locationMaxAge,
    @NotEmpty List<@Positive Integer> searchRadiiKm,
    @Positive int maxSearchRadiusKm
) {

    public DispatchProperties {
        searchRadiiKm = List.copyOf(searchRadiiKm);
    }
}
