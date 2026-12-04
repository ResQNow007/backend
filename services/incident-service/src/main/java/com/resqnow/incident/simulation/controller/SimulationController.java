package com.resqnow.incident.simulation.controller;

import com.resqnow.incident.simulation.dto.CreateSimulationRequest;
import com.resqnow.incident.simulation.dto.SimulationResponse;
import com.resqnow.incident.simulation.dto.SimulationSummary;
import com.resqnow.incident.simulation.service.SimulationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Module de simulation : des secouristes virtuels se déplacent vers une cible,
 * le mouvement étant calculé côté base avec les fonctions spatiales PostGIS.
 * Réservé aux administrateurs. N'affecte aucun incident réel.
 */
@RestController
@RequestMapping("/api/v1/simulations")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class SimulationController {

    private final SimulationService simulationService;

    @PostMapping
    public ResponseEntity<SimulationResponse> create(
        @AuthenticationPrincipal UUID userId,
        @Valid @RequestBody CreateSimulationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(simulationService.create(userId, request));
    }

    @GetMapping
    public ResponseEntity<List<SimulationSummary>> list() {
        return ResponseEntity.ok(simulationService.listRecent());
    }

    @GetMapping("/{id}")
    public ResponseEntity<SimulationResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(simulationService.get(id));
    }

    @PostMapping("/{id}/pause")
    public ResponseEntity<SimulationResponse> pause(@PathVariable UUID id) {
        return ResponseEntity.ok(simulationService.pause(id));
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<SimulationResponse> resume(@PathVariable UUID id) {
        return ResponseEntity.ok(simulationService.resume(id));
    }

    @PostMapping("/{id}/stop")
    public ResponseEntity<SimulationResponse> stop(@PathVariable UUID id) {
        return ResponseEntity.ok(simulationService.stop(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        simulationService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
