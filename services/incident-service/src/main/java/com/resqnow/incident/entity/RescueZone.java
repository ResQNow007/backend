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
import org.locationtech.jts.geom.Polygon;

import java.time.Instant;
import java.util.UUID;

/**
 * <<FeatureType>> RescueZone — Zone de secours / caserne.
 * Stocke un POLYGON PostGIS (SRID 4326) pour les périmètres d'intervention.
 * Illustre ST_Within, ST_Intersects, ST_Buffer (Slides 38-41).
 */
@Entity
@Table(name = "rescue_zones")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RescueZone {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "risk_level", nullable = false, length = 20)
    private String riskLevel;

    @Column
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    /**
     * <<GeometryProperty>> perimeter : Polygon
     */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(nullable = false, columnDefinition = "geometry(Polygon,4326)")
    private Polygon geom;
}
