package com.resqnow.geolocation.controller;

import com.resqnow.geolocation.dto.request.LocationUpdateRequest;
import com.resqnow.geolocation.dto.response.LocationResponse;
import com.resqnow.geolocation.dto.response.NearbyRespondersResponse;
import com.resqnow.geolocation.service.GeolocationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/v1/locations")
@RequiredArgsConstructor
public class LocationController {

    private final GeolocationService geolocationService;

    @PostMapping
    public ResponseEntity<LocationResponse> updateLocation(
        @AuthenticationPrincipal UUID userId,
        @Valid @RequestBody LocationUpdateRequest request
    ) {
        return ResponseEntity.ok(geolocationService.updateLocation(userId, request));
    }

    @PostMapping("/stream")
    public ResponseEntity<Void> streamLocation(
        @AuthenticationPrincipal UUID userId,
        @Valid @RequestBody LocationUpdateRequest request
    ) {
        geolocationService.streamLocation(userId, request);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/tile/{tilePrefix}")
    @PreAuthorize("hasAnyRole('RESPONDER', 'ADMIN')")
    public ResponseEntity<java.util.List<LocationResponse>> findByTilePrefix(
        @PathVariable String tilePrefix
    ) {
        return ResponseEntity.ok(geolocationService.findByTilePrefix(tilePrefix));
    }

    @GetMapping("/me")
    public ResponseEntity<LocationResponse> getOwnLocation(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(geolocationService.getOwnLocation(userId));
    }

    @GetMapping("/responders/nearby")
    @PreAuthorize("hasAnyRole('USER', 'RESPONDER', 'ADMIN')")
    public ResponseEntity<NearbyRespondersResponse> findNearbyResponders(
        @RequestParam @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @RequestParam @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
        @RequestParam(defaultValue = "false") boolean progressive,
        @RequestParam(required = false) @DecimalMin(value = "0.001") Double radiusKm
    ) {
        NearbyRespondersResponse response = progressive
            ? geolocationService.findRespondersWithProgressiveRadius(latitude, longitude)
            : geolocationService.findNearbyResponders(latitude, longitude, radiusKm == null ? 1d : radiusKm);
        return ResponseEntity.ok(response);
    }
}
