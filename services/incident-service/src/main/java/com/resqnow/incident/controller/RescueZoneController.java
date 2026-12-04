package com.resqnow.incident.controller;

import com.resqnow.incident.dto.request.CreateRescueZoneRequest;
import com.resqnow.incident.dto.request.UpdateRescueZoneRequest;
import com.resqnow.incident.dto.response.RescueZoneResponse;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.service.RescueZoneService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/v1/rescue-zones")
@RequiredArgsConstructor
public class RescueZoneController {

    private final RescueZoneService rescueZoneService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RescueZoneResponse> create(
        @AuthenticationPrincipal UUID adminId,
        @Valid @RequestBody CreateRescueZoneRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(rescueZoneService.createZone(adminId, request));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RESPONDER')")
    public ResponseEntity<List<RescueZoneResponse>> list(
        @RequestParam(required = false) Boolean active,
        @RequestParam(required = false) RiskLevel riskLevel,
        Authentication authentication
    ) {
        boolean isAdmin = CurrentUser.from(authentication).administrator();
        return ResponseEntity.ok(rescueZoneService.listZones(active, riskLevel, isAdmin));
    }

    @GetMapping("/containing")
    @PreAuthorize("hasAnyRole('ADMIN', 'RESPONDER')")
    public ResponseEntity<List<RescueZoneResponse>> findContainingPoint(
        @RequestParam @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @RequestParam @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude
    ) {
        return ResponseEntity.ok(rescueZoneService.findZonesContainingPoint(latitude, longitude));
    }

    @GetMapping("/intersecting")
    @PreAuthorize("hasAnyRole('ADMIN', 'RESPONDER')")
    public ResponseEntity<List<RescueZoneResponse>> findIntersectingBuffer(
        @RequestParam @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @RequestParam @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
        @RequestParam(defaultValue = "500") @DecimalMin("10.0") @DecimalMax("50000.0") Double bufferMeters
    ) {
        return ResponseEntity.ok(rescueZoneService.findZonesIntersectingBuffer(latitude, longitude, bufferMeters));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'RESPONDER')")
    public ResponseEntity<RescueZoneResponse> getById(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        boolean isAdmin = CurrentUser.from(authentication).administrator();
        return ResponseEntity.ok(rescueZoneService.getZone(id, isAdmin));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RescueZoneResponse> update(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateRescueZoneRequest request
    ) {
        return ResponseEntity.ok(rescueZoneService.updateZone(id, request));
    }

    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RescueZoneResponse> deactivate(@PathVariable UUID id) {
        return ResponseEntity.ok(rescueZoneService.deactivateZone(id));
    }

    @PatchMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RescueZoneResponse> activate(@PathVariable UUID id) {
        return ResponseEntity.ok(rescueZoneService.activateZone(id));
    }
}
