package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.CreateRescueZoneRequest;
import com.resqnow.incident.dto.request.UpdateRescueZoneRequest;
import com.resqnow.incident.dto.response.RescueZoneResponse;
import com.resqnow.incident.entity.RescueZone;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.exception.ResourceNotFoundException;
import com.resqnow.incident.mapper.RescueZoneMapper;
import com.resqnow.incident.repository.RescueZoneRepository;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RescueZoneService {

    private final RescueZoneRepository rescueZoneRepository;

    @Transactional
    public RescueZoneResponse createZone(UUID adminId, CreateRescueZoneRequest request) {
        Polygon polygon = RescueZoneMapper.toPolygon(request.geometry());
        Instant now = Instant.now();

        RescueZone zone = RescueZone.builder()
            .name(normalizeRequiredName(request.name()))
            .riskLevel(request.riskLevel())
            .description(normalizeDescription(request.description()))
            .active(true)
            .createdAt(now)
            .updatedAt(now)
            .createdBy(adminId)
            .geom(polygon)
            .build();

        return RescueZoneMapper.toResponse(rescueZoneRepository.save(zone));
    }

    @Transactional(readOnly = true)
    public List<RescueZoneResponse> listZones(Boolean active, RiskLevel riskLevel, boolean isAdmin) {
        Boolean effectiveActive = isAdmin ? active : Boolean.TRUE;
        List<RescueZone> zones;

        if (effectiveActive != null && riskLevel != null) {
            zones = rescueZoneRepository.findByActiveAndRiskLevelOrderByCreatedAtDesc(effectiveActive, riskLevel);
        } else if (effectiveActive != null) {
            zones = rescueZoneRepository.findByActiveOrderByCreatedAtDesc(effectiveActive);
        } else if (riskLevel != null) {
            zones = rescueZoneRepository.findByRiskLevelOrderByCreatedAtDesc(riskLevel);
        } else {
            zones = rescueZoneRepository.findAllByOrderByCreatedAtDesc();
        }

        return zones.stream().map(RescueZoneMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public RescueZoneResponse getZone(UUID zoneId, boolean isAdmin) {
        RescueZone zone = getRequiredZone(zoneId);
        if (!isAdmin && !zone.isActive()) {
            throw new ResourceNotFoundException("Rescue zone not found");
        }
        return RescueZoneMapper.toResponse(zone);
    }

    @Transactional
    public RescueZoneResponse updateZone(UUID zoneId, UpdateRescueZoneRequest request) {
        RescueZone zone = getRequiredZone(zoneId);
        zone.setName(normalizeRequiredName(request.name()));
        zone.setRiskLevel(request.riskLevel());
        zone.setDescription(normalizeDescription(request.description()));

        if (request.geometry() != null && !request.geometry().isNull()) {
            zone.setGeom(RescueZoneMapper.toPolygon(request.geometry()));
        }
        if (request.active() != null) {
            zone.setActive(request.active());
        }
        zone.setUpdatedAt(Instant.now());

        return RescueZoneMapper.toResponse(rescueZoneRepository.save(zone));
    }

    @Transactional
    public RescueZoneResponse deactivateZone(UUID zoneId) {
        RescueZone zone = getRequiredZone(zoneId);
        if (zone.isActive()) {
            zone.setActive(false);
            zone.setUpdatedAt(Instant.now());
            zone = rescueZoneRepository.save(zone);
        }
        return RescueZoneMapper.toResponse(zone);
    }

    @Transactional
    public RescueZoneResponse activateZone(UUID zoneId) {
        RescueZone zone = getRequiredZone(zoneId);
        if (!zone.isActive()) {
            zone.setActive(true);
            zone.setUpdatedAt(Instant.now());
            zone = rescueZoneRepository.save(zone);
        }
        return RescueZoneMapper.toResponse(zone);
    }

    @Transactional(readOnly = true)
    public List<RescueZoneResponse> findZonesContainingPoint(double latitude, double longitude) {
        return rescueZoneRepository.findActiveZonesContainingPoint(latitude, longitude).stream()
            .map(RescueZoneMapper::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<RescueZoneResponse> findZonesIntersectingBuffer(
        double latitude,
        double longitude,
        double bufferMeters
    ) {
        return rescueZoneRepository.findZonesIntersectingBuffer(latitude, longitude, bufferMeters).stream()
            .map(RescueZoneMapper::toResponse)
            .toList();
    }

    private RescueZone getRequiredZone(UUID zoneId) {
        return rescueZoneRepository.findById(zoneId)
            .orElseThrow(() -> new ResourceNotFoundException("Rescue zone not found"));
    }

    private String normalizeRequiredName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Zone name is required");
        }
        return name.trim();
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
