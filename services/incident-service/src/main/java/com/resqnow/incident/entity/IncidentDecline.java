package com.resqnow.incident.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "incident_declines",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_incident_decline",
        columnNames = {"incident_id", "responder_id"}
    )
)
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IncidentDecline {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "incident_id", nullable = false, updatable = false)
    private UUID incidentId;

    @Column(name = "responder_id", nullable = false, updatable = false)
    private UUID responderId;

    @Column(name = "declined_at", nullable = false, updatable = false)
    private Instant declinedAt;
}
