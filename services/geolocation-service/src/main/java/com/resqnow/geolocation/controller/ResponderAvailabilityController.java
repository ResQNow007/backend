package com.resqnow.geolocation.controller;

import com.resqnow.geolocation.dto.request.UpdateAvailabilityRequest;
import com.resqnow.geolocation.dto.response.AvailabilityResponse;
import com.resqnow.geolocation.service.GeolocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/responders/availability")
@RequiredArgsConstructor
public class ResponderAvailabilityController {

    private final GeolocationService geolocationService;

    @PatchMapping
    @PreAuthorize("hasRole('RESPONDER')")
    public ResponseEntity<AvailabilityResponse> updateAvailability(
        @AuthenticationPrincipal UUID responderId,
        @Valid @RequestBody UpdateAvailabilityRequest request
    ) {
        return ResponseEntity.ok(geolocationService.updateAvailability(responderId, request));
    }
}
