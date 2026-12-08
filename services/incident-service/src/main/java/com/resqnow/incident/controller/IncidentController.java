package com.resqnow.incident.controller;

import com.resqnow.incident.dto.request.CreateIncidentRequest;
import com.resqnow.incident.dto.request.UpdateResponderStatusRequest;
import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.dto.response.IncidentTrackingResponse;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.service.IncidentService;
import tools.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/v1/incidents")
@RequiredArgsConstructor
public class IncidentController {

    private final IncidentService incidentService;

    @PostMapping
    public ResponseEntity<IncidentResponse> create(
        @AuthenticationPrincipal UUID userId,
        @Valid @RequestBody CreateIncidentRequest request,
        Authentication authentication
    ) {
        IncidentResponse created = incidentService.createIncident(userId, request);
        IncidentResponse body = CurrentUser.isResponderOrAdmin(authentication)
            ? created
            : created.withoutZoneDetails();
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping("/my")
    public ResponseEntity<List<IncidentResponse>> getMyIncidents(
        @AuthenticationPrincipal UUID userId,
        Authentication authentication
    ) {
        List<IncidentResponse> list = incidentService.getMyIncidents(userId);
        if (!CurrentUser.isResponderOrAdmin(authentication)) {
            list = list.stream().map(IncidentResponse::withoutZoneDetails).toList();
        }
        return ResponseEntity.ok(list);
    }

    @GetMapping("/interventions")
    @PreAuthorize("hasAnyRole('RESPONDER', 'ADMIN')")
    public ResponseEntity<List<IncidentResponse>> getMyInterventions(@AuthenticationPrincipal UUID responderId) {
        return ResponseEntity.ok(incidentService.getMyInterventions(responderId));
    }

    @GetMapping("/nearby")
    @PreAuthorize("hasAnyRole('RESPONDER', 'ADMIN')")
    public ResponseEntity<List<IncidentResponse>> findNearby(
        @RequestParam @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @RequestParam @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
        @RequestParam(defaultValue = "10") @DecimalMin(value = "0.001") @DecimalMax("100.0") Double radiusKm
    ) {
        return ResponseEntity.ok(incidentService.findActiveIncidentsNearby(latitude, longitude, radiusKm));
    }

    @GetMapping("/in-zone")
    @PreAuthorize("hasAnyRole('RESPONDER', 'ADMIN')")
    public ResponseEntity<List<IncidentResponse>> findInRiskZone(
        @RequestParam(required = false) UUID zoneId,
        @RequestParam(required = false) RiskLevel riskLevel,
        @RequestParam(defaultValue = "false") boolean includeResolved
    ) {
        return ResponseEntity.ok(incidentService.findIncidentsInZone(zoneId, riskLevel, includeResolved));
    }

    @GetMapping("/{incidentId}/security-perimeter")
    public ResponseEntity<JsonNode> getSecurityPerimeter(
        @PathVariable UUID incidentId,
        @RequestParam(defaultValue = "500") @DecimalMin("10.0") @DecimalMax("10000.0") Double bufferMeters,
        Authentication authentication
    ) {
        return ResponseEntity.ok(
            incidentService.getSecurityPerimeter(incidentId, bufferMeters, CurrentUser.from(authentication))
        );
    }

    @GetMapping("/{incidentId}/tracking")
    public ResponseEntity<IncidentTrackingResponse> getTracking(
        @PathVariable UUID incidentId,
        Authentication authentication
    ) {
        return ResponseEntity.ok(
            incidentService.getTracking(incidentId, CurrentUser.from(authentication))
        );
    }

    @GetMapping("/{incidentId}")
    public ResponseEntity<IncidentResponse> getById(
        @PathVariable UUID incidentId,
        Authentication authentication
    ) {
        IncidentResponse incident = incidentService.getIncident(incidentId, CurrentUser.from(authentication));
        if (!CurrentUser.isResponderOrAdmin(authentication)) {
            incident = incident.withoutZoneDetails();
        }
        return ResponseEntity.ok(incident);
    }

    @GetMapping("/{incidentId}/responders")
    public ResponseEntity<List<IncidentResponderResponse>> getResponders(
        @PathVariable UUID incidentId,
        Authentication authentication
    ) {
        return ResponseEntity.ok(incidentService.getResponders(incidentId, CurrentUser.from(authentication)));
    }

    @PostMapping("/{incidentId}/accept")
    @PreAuthorize("hasRole('RESPONDER')")
    public ResponseEntity<IncidentResponderResponse> accept(
        @PathVariable UUID incidentId,
        @AuthenticationPrincipal UUID responderId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(incidentService.accept(incidentId, responderId));
    }

    @PostMapping("/{incidentId}/decline")
    @PreAuthorize("hasRole('RESPONDER')")
    public ResponseEntity<Void> decline(
        @PathVariable UUID incidentId,
        @AuthenticationPrincipal UUID responderId
    ) {
        incidentService.decline(incidentId, responderId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{incidentId}/responders/status")
    @PreAuthorize("hasRole('RESPONDER')")
    public ResponseEntity<IncidentResponderResponse> updateResponderStatus(
        @PathVariable UUID incidentId,
        @AuthenticationPrincipal UUID responderId,
        @Valid @RequestBody UpdateResponderStatusRequest request
    ) {
        return ResponseEntity.ok(incidentService.updateResponderStatus(incidentId, responderId, request));
    }

    @PatchMapping("/{incidentId}/resolve")
    public ResponseEntity<IncidentResponse> resolve(@PathVariable UUID incidentId, Authentication authentication) {
        return ResponseEntity.ok(incidentService.resolve(incidentId, CurrentUser.from(authentication)));
    }

    @PatchMapping("/{incidentId}/cancel")
    public ResponseEntity<IncidentResponse> cancel(@PathVariable UUID incidentId, Authentication authentication) {
        return ResponseEntity.ok(incidentService.cancel(incidentId, CurrentUser.from(authentication)));
    }
}
