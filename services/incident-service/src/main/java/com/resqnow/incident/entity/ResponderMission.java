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

    @Column(name = "last_latitude")
    private Double lastLatitude;

    @Column(name = "last_longitude")
    private Double lastLongitude;

    @Column(name = "last_accuracy")
    private Double lastAccuracy;

    @Column(name = "last_recorded_at")
    private Instant lastRecordedAt;

    @Column(name = "sequence", nullable = false)
    @Builder.Default
    private long sequence = 0L;

    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "route_raw", columnDefinition = "geometry(LineString,4326)")
    private LineString routeRaw;

    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "route_simplified", columnDefinition = "geometry(LineString,4326)")
    private LineString routeSimplified;
}
