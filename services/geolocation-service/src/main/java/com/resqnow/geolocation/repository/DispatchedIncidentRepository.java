package com.resqnow.geolocation.repository;

import com.resqnow.geolocation.entity.DispatchedIncident;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface DispatchedIncidentRepository extends JpaRepository<DispatchedIncident, UUID> {
}
