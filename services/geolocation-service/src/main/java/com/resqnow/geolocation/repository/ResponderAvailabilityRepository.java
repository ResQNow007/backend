package com.resqnow.geolocation.repository;

import com.resqnow.geolocation.entity.ResponderAvailability;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ResponderAvailabilityRepository extends JpaRepository<ResponderAvailability, UUID> {
}
