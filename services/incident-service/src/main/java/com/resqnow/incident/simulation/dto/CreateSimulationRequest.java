package com.resqnow.incident.simulation.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.UUID;

/**
 * Cible : soit {@code incidentId} (incident réel existant), soit {@code latitude}/{@code longitude}.
 * Les autres champs sont optionnels (valeurs par défaut appliquées par le service).
 */
public record CreateSimulationRequest(
    UUID incidentId,
    @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
    @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
    @Min(1) @Max(20) Integer respondersCount,
    @DecimalMin("300.0") @DecimalMax("20000.0") Double spawnRadiusMeters,
    @DecimalMin("5.0") @DecimalMax("130.0") Double speedKmh,
    @DecimalMin("1.0") @DecimalMax("120.0") Double timeScale,
    @DecimalMin("50.0") @DecimalMax("5000.0") Double approachRadiusMeters,
    @DecimalMin("5.0") @DecimalMax("200.0") Double arrivalRadiusMeters
) {
}
