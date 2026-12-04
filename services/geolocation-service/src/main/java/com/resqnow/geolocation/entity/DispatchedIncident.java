package com.resqnow.geolocation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dispatched_incidents")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DispatchedIncident {

    @Id
    @Column(name = "incident_id", nullable = false, updatable = false)
    private UUID incidentId;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "matched_radius_km")
    private Integer matchedRadiusKm;

    @Column(name = "notified_count", nullable = false)
    private int notifiedCount;

    @Column(name = "dispatched_at", nullable = false)
    private Instant dispatchedAt;
}
