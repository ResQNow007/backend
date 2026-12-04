package com.resqnow.incident.simulation.entity;

import com.resqnow.incident.simulation.enums.SimulatedResponderStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.UUID;

/**
 * Secouriste virtuel d'une simulation.
 *
 * Toutes les écritures passent par des requêtes SQL spatiales natives
 * ({@code SimulatedResponderRepository}) : le mapping JPA est en lecture seule
 * et sert uniquement à décrire la table (création par Hibernate).
 */
@Entity
@Table(name = "simulated_responders")
@Getter
@NoArgsConstructor
public class SimulatedResponder {

    @Id
    private UUID id;

    @Column(name = "simulation_id", nullable = false, insertable = false, updatable = false)
    private UUID simulationId;

    @Column(nullable = false, length = 60, insertable = false, updatable = false)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, insertable = false, updatable = false)
    private SimulatedResponderStatus status;

    @Column(name = "speed_mps", nullable = false, insertable = false, updatable = false)
    private double speedMps;

    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "start_point", nullable = false, insertable = false, updatable = false,
        columnDefinition = "geometry(Point,4326)")
    private Point startPoint;

    /** Itinéraire planifié : LineString départ -> point de passage -> cible. */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(nullable = false, insertable = false, updatable = false,
        columnDefinition = "geometry(LineString,4326)")
    private LineString route;

    /** Position courante, interpolée sur l'itinéraire (ST_LineInterpolatePoint). */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(nullable = false, insertable = false, updatable = false,
        columnDefinition = "geometry(Point,4326)")
    private Point position;

    /** Trace effectivement parcourue, enrichie à chaque pas (ST_AddPoint). */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "traveled_path", nullable = false, insertable = false, updatable = false,
        columnDefinition = "geometry(LineString,4326)")
    private LineString traveledPath;

    /** Fraction de l'itinéraire parcourue, entre 0 et 1. */
    @Column(nullable = false, insertable = false, updatable = false)
    private double progress;

    @Column(name = "route_length_m", nullable = false, insertable = false, updatable = false)
    private double routeLengthMeters;

    @Column(name = "remaining_m", nullable = false, insertable = false, updatable = false)
    private double remainingMeters;

    @Column(name = "distance_to_target_m", nullable = false, insertable = false, updatable = false)
    private double distanceToTargetMeters;

    @Column(name = "heading_deg", insertable = false, updatable = false)
    private Double headingDeg;

    @Column(name = "arrival_rank", insertable = false, updatable = false)
    private Integer arrivalRank;

    @Column(name = "arrived_after_s", insertable = false, updatable = false)
    private Double arrivedAfterSeconds;

    @Column(name = "arrived_at", insertable = false, updatable = false)
    private Instant arrivedAt;
}
