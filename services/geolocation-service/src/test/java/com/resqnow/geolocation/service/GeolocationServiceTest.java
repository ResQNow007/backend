package com.resqnow.geolocation.service;

import com.resqnow.geolocation.config.DispatchProperties;
import com.resqnow.geolocation.dto.request.LocationUpdateRequest;
import com.resqnow.geolocation.dto.response.AvailabilityResponse;
import com.resqnow.geolocation.dto.response.LocationResponse;
import com.resqnow.geolocation.dto.response.NearbyRespondersResponse;
import com.resqnow.geolocation.entity.ResponderAvailability;
import com.resqnow.geolocation.exception.InvalidSearchRadiusException;
import com.resqnow.geolocation.kafka.GpsLocationProducer;
import com.resqnow.geolocation.model.NearbyResponderProjection;
import com.resqnow.geolocation.repository.ResponderAvailabilityRepository;
import com.resqnow.geolocation.repository.UserLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GeolocationServiceTest {

    @Mock
    private UserLocationRepository locationRepository;

    @Mock
    private ResponderAvailabilityRepository availabilityRepository;

    @Mock
    private NearbyResponderProjection projection;

    @Mock
    private GpsLocationProducer gpsLocationProducer;

    private GeolocationService geolocationService;

    @BeforeEach
    void setUp() {
        DispatchProperties properties = new DispatchProperties(Duration.ofSeconds(90), List.of(1, 3, 5, 10), 10);
        geolocationService = new GeolocationService(locationRepository, availabilityRepository, properties, gpsLocationProducer);
    }

    @Test
    void returnsOnlyFreshAvailableRespondersWithinRequestedRadius() {
        UUID responderId = UUID.randomUUID();
        when(projection.getResponderId()).thenReturn(responderId);
        when(projection.getDistanceMeters()).thenReturn(420.5d);
        when(locationRepository.findAvailableRespondersNearby(eq(33.57d), eq(-7.59d), eq(1_000d), any(Instant.class)))
            .thenReturn(List.of(projection));

        NearbyRespondersResponse response = geolocationService.findNearbyResponders(33.57d, -7.59d, 1d);

        assertThat(response.radiusKm()).isEqualTo(1d);
        assertThat(response.responders()).singleElement().satisfies(responder -> {
            assertThat(responder.responderId()).isEqualTo(responderId);
            assertThat(responder.distanceMeters()).isEqualTo(420.5d);
        });
        verify(locationRepository).findAvailableRespondersNearby(eq(33.57d), eq(-7.59d), eq(1_000d), any(Instant.class));
    }

    @Test
    void progressivelyExpandsTheSearchUntilRespondersAreFound() {
        UUID responderId = UUID.randomUUID();
        when(projection.getResponderId()).thenReturn(responderId);
        when(projection.getDistanceMeters()).thenReturn(1_500d);
        when(locationRepository.findAvailableRespondersNearby(eq(1d), eq(2d), eq(1_000d), any(Instant.class)))
            .thenReturn(List.of());
        when(locationRepository.findAvailableRespondersNearby(eq(1d), eq(2d), eq(3_000d), any(Instant.class)))
            .thenReturn(List.of(projection));

        NearbyRespondersResponse response = geolocationService.findRespondersWithProgressiveRadius(1d, 2d);

        assertThat(response.radiusKm()).isEqualTo(3d);
        assertThat(response.responders()).hasSize(1);
        verify(locationRepository).findAvailableRespondersNearby(eq(1d), eq(2d), eq(1_000d), any(Instant.class));
        verify(locationRepository).findAvailableRespondersNearby(eq(1d), eq(2d), eq(3_000d), any(Instant.class));
    }

    @Test
    void rejectsRadiusLargerThanTheConfiguredMaximum() {
        assertThatThrownBy(() -> geolocationService.findNearbyResponders(1d, 2d, 11d))
            .isInstanceOf(InvalidSearchRadiusException.class)
            .hasMessageContaining("no greater than 10 km");
    }

    @Test
    void upsertsLocationAndPublishesKafkaEvent() {
        UUID userId = UUID.randomUUID();
        LocationUpdateRequest request = new LocationUpdateRequest(33.7d, -7.35d, 10d);

        LocationResponse response = geolocationService.updateLocation(userId, request);

        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.latitude()).isEqualTo(33.7d);
        assertThat(response.longitude()).isEqualTo(-7.35d);
        verify(locationRepository).upsertLocation(eq(userId), eq(33.7d), eq(-7.35d), eq(10d), any(Instant.class));
        verify(gpsLocationProducer).sendLocationUpdate(any());
    }

    @Test
    void returnsPersistedAvailabilityOrFalseByDefault() {
        UUID responderId = UUID.randomUUID();
        Instant updatedAt = Instant.now();
        when(availabilityRepository.findById(responderId))
            .thenReturn(Optional.of(ResponderAvailability.builder()
                .responderId(responderId)
                .available(true)
                .updatedAt(updatedAt)
                .build()));

        AvailabilityResponse existing = geolocationService.getAvailability(responderId);
        assertThat(existing.responderId()).isEqualTo(responderId);
        assertThat(existing.available()).isTrue();
        assertThat(existing.updatedAt()).isEqualTo(updatedAt);

        UUID unknownResponder = UUID.randomUUID();
        when(availabilityRepository.findById(unknownResponder)).thenReturn(Optional.empty());

        AvailabilityResponse fallback = geolocationService.getAvailability(unknownResponder);
        assertThat(fallback.responderId()).isEqualTo(unknownResponder);
        assertThat(fallback.available()).isFalse();
        assertThat(fallback.updatedAt()).isNull();
    }
}
