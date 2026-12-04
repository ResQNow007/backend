package com.resqnow.incident.entity;

import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.RiskLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "incidents")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "description")
    private String description;

    /**
     * Kept for backward-compatibility with existing code that reads lat/lon directly.
     * The authoritative spatial data is stored in {@link #location}.
     */
    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    /**
     * PostGIS GEOMETRY(Point, 4326) column with GiST index.
     * Used for all spatial queries: ST_DWithin, KNN (<->), ST_Within, etc.
     */
    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(nullable = false, columnDefinition = "geometry(Point,4326)")
    private Point location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IncidentStatus status;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "dispatch_status", length = 30)
    private DispatchStatus dispatchStatus = DispatchStatus.PENDING;

    @Column(name = "notified_responders_count")
    private Integer notifiedRespondersCount;

    @Column(name = "rescue_zone_id")
    private UUID rescueZoneId;

    @Column(name = "rescue_zone_name", length = 100)
    private String rescueZoneName;

    @Enumerated(EnumType.STRING)
    @Column(name = "zone_risk_level", length = 20)
    private RiskLevel zoneRiskLevel;

    @Column(name = "matched_zones_count")
    private Integer matchedZonesCount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
