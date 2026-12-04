package com.resqnow.incident.simulation.entity;

import com.resqnow.incident.simulation.enums.SimulationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.UUID;

/**
 * Une session de simulation : une cible (point de l'incident) et des paramètres de déplacement.
 * Les secouristes simulés sont stockés dans {@link SimulatedResponder}.
 */
@Entity
@Table(name = "simulation_runs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SimulationRun {

    @Id
    private UUID id;

    /** Incident réel servant de cible (optionnel : la cible peut être un point libre). */
    @Column(name = "incident_id")
    private UUID incidentId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SimulationStatus status;

    /** Point cible GEOMETRY(Point, 4326). */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(nullable = false, columnDefinition = "geometry(Point,4326)")
    private Point target;

    @Column(name = "responders_count", nullable = false)
    private int respondersCount;

    @Column(name = "spawn_radius_m", nullable = false)
    private double spawnRadiusMeters;

    @Column(name = "speed_kmh", nullable = false)
    private double speedKmh;

    /** Facteur d'accélération : 1 seconde réelle = timeScale secondes simulées. */
    @Column(name = "time_scale", nullable = false)
    private double timeScale;

    @Column(name = "approach_radius_m", nullable = false)
    private double approachRadiusMeters;

    @Column(name = "arrival_radius_m", nullable = false)
    private double arrivalRadiusMeters;

    @Column(name = "simulated_elapsed_s", nullable = false)
    private double simulatedElapsedSeconds;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_tick_at")
    private Instant lastTickAt;

    @Column(name = "completed_at")
    private Instant completedAt;
}
