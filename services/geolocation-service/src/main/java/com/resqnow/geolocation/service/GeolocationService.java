package com.resqnow.geolocation.service;

import com.resqnow.geolocation.config.DispatchProperties;
import com.resqnow.geolocation.dto.request.LocationUpdateRequest;
import com.resqnow.geolocation.dto.request.UpdateAvailabilityRequest;
import com.resqnow.geolocation.dto.response.AvailabilityResponse;
import com.resqnow.geolocation.dto.response.LocationResponse;
import com.resqnow.geolocation.dto.response.NearbyResponderResponse;
import com.resqnow.geolocation.dto.response.NearbyRespondersResponse;
import com.resqnow.geolocation.entity.ResponderAvailability;
import com.resqnow.geolocation.entity.UserLocation;
import com.resqnow.geolocation.exception.InvalidSearchRadiusException;
import com.resqnow.geolocation.exception.ResourceNotFoundException;
import com.resqnow.geolocation.kafka.GpsLocationEvent;
import com.resqnow.geolocation.kafka.GpsLocationProducer;
import com.resqnow.geolocation.mapper.LocationMapper;
import com.resqnow.geolocation.repository.ResponderAvailabilityRepository;
import com.resqnow.geolocation.repository.UserLocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GeolocationService {

    private static final double METERS_PER_KILOMETER = 1_000d;

    private final UserLocationRepository locationRepository;
    private final ResponderAvailabilityRepository availabilityRepository;
    private final DispatchProperties dispatchProperties;
    private final GpsLocationProducer gpsLocationProducer;

    @Transactional
    public LocationResponse updateLocation(UUID userId, LocationUpdateRequest request) {
        UserLocation location = locationRepository.findById(userId)
            .orElseGet(() -> UserLocation.builder().userId(userId).build());

        Instant now = Instant.now();
        location.setLocation(LocationMapper.toPoint(request.latitude(), request.longitude()));
        location.setAccuracy(request.accuracy());
        location.setUpdatedAt(now);

        LocationResponse response = LocationMapper.toLocationResponse(locationRepository.save(location));
        gpsLocationProducer.sendLocationUpdate(
            new GpsLocationEvent(userId, request.latitude(), request.longitude(), request.accuracy(), now)
        );
        return response;
    }

    /**
     * Publie la position GPS de manière asynchrone sur Kafka (topic "gps-locations")
     * sans écriture synchrone en base de données (Pipeline GPS Slide 104).
     */
    public void streamLocation(UUID userId, LocationUpdateRequest request) {
        gpsLocationProducer.sendLocationUpdate(
            new GpsLocationEvent(userId, request.latitude(), request.longitude(), request.accuracy(), Instant.now())
        );
    }

    @Transactional(readOnly = true)
    public List<LocationResponse> findByTilePrefix(String tilePrefix) {
        return locationRepository.findByTilePrefix(tilePrefix).stream()
            .map(LocationMapper::toLocationResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public LocationResponse getOwnLocation(UUID userId) {
        return locationRepository.findById(userId)
            .map(LocationMapper::toLocationResponse)
            .orElseThrow(() -> new ResourceNotFoundException("Location not found"));
    }

    @Transactional
    public AvailabilityResponse updateAvailability(UUID responderId, UpdateAvailabilityRequest request) {
        ResponderAvailability availability = availabilityRepository.findById(responderId)
            .orElseGet(() -> ResponderAvailability.builder().responderId(responderId).build());
        availability.setAvailable(request.available());

        return LocationMapper.toAvailabilityResponse(availabilityRepository.save(availability));
    }

    @Transactional(readOnly = true)
    public NearbyRespondersResponse findNearbyResponders(double latitude, double longitude, double radiusKm) {
        validateRadius(radiusKm);
        return findWithinRadius(latitude, longitude, radiusKm);
    }

    /**
     * Used by dispatching: try configured radii in sequence and stop at the first radius with responders.
     */
    @Transactional(readOnly = true)
    public NearbyRespondersResponse findRespondersWithProgressiveRadius(double latitude, double longitude) {
        for (Integer radiusKm : dispatchProperties.searchRadiiKm()) {
            NearbyRespondersResponse response = findWithinRadius(latitude, longitude, radiusKm);
            if (!response.responders().isEmpty()) {
                return response;
            }
        }
        int finalRadius = dispatchProperties.searchRadiiKm().getLast();
        return new NearbyRespondersResponse(finalRadius, List.of());
    }

    private NearbyRespondersResponse findWithinRadius(double latitude, double longitude, double radiusKm) {
        Instant freshnessThreshold = Instant.now().minus(dispatchProperties.locationMaxAge());
        List<NearbyResponderResponse> responders = locationRepository.findAvailableRespondersNearby(
                latitude,
                longitude,
                radiusKm * METERS_PER_KILOMETER,
                freshnessThreshold
            ).stream()
            .map(LocationMapper::toNearbyResponderResponse)
            .toList();
        return new NearbyRespondersResponse(radiusKm, responders);
    }

    private void validateRadius(double radiusKm) {
        if (radiusKm <= 0 || radiusKm > dispatchProperties.maxSearchRadiusKm()) {
            throw new InvalidSearchRadiusException(
                "Radius must be greater than 0 and no greater than " + dispatchProperties.maxSearchRadiusKm() + " km"
            );
        }
    }
}
