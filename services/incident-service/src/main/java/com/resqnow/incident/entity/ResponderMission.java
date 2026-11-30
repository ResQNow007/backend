package com.resqnow.incident.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.LineString;

import java.time.Instant;
import java.util.UUID;

/**
 * <<FeatureType>> ResponderMission — Trajet d'un secouriste vers un incident.
 * Stocke un LINESTRING PostGIS (SRID 4326) pour le tracé brut et simplifié.
 * Illustre ST_Length, ST_Simplify (Douglas-Peucker, Slides 80-81).
 */
@Entity
@Table(name = "responder_missions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResponderMission {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "responder_id", nullable = false)
    private UUID responderId;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "started_at", nullable = false)
    @Builder.Default
    private Instant startedAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    /**
     * <<GeometryProperty>> route_raw : LineString — Trajet brut enregistré via Kafka
     */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "route_raw", columnDefinition = "geometry(LineString,4326)")
    private LineString routeRaw;

    /**
     * <<GeometryProperty>> route_simplified : LineString — Trajet allégé (Douglas-Peucker)
     */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "route_simplified", columnDefinition = "geometry(LineString,4326)")
    private LineString routeSimplified;
}
