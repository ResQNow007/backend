package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.CreateRescueZoneRequest;
import com.resqnow.incident.dto.request.UpdateRescueZoneRequest;
import com.resqnow.incident.dto.response.RescueZoneResponse;
import com.resqnow.incident.entity.RescueZone;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.exception.ResourceNotFoundException;
import com.resqnow.incident.mapper.RescueZoneMapper;
import com.resqnow.incident.repository.RescueZoneRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RescueZoneServiceTest {

    @Mock
    private RescueZoneRepository rescueZoneRepository;

    @InjectMocks
    private RescueZoneService rescueZoneService;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    private JsonNode samplePolygonJson() throws Exception {
        return objectMapper.readTree("""
            {
              "type": "Polygon",
              "coordinates": [[
                [-7.62, 33.58],
                [-7.60, 33.58],
                [-7.60, 33.60],
                [-7.62, 33.60],
                [-7.62, 33.58]
              ]]
            }
            """);
    }

    @Test
    void createsActiveZoneWithCreatedByAndGeoJson() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID zoneId = UUID.randomUUID();
        when(rescueZoneRepository.save(any(RescueZone.class))).thenAnswer(inv -> {
            RescueZone z = inv.getArgument(0);
            z.setId(zoneId);
            return z;
        });

        RescueZoneResponse response = rescueZoneService.createZone(
            adminId,
            new CreateRescueZoneRequest("Zone Portuaire", RiskLevel.HIGH, "Risque industriel", samplePolygonJson())
        );

        assertThat(response.id()).isEqualTo(zoneId);
        assertThat(response.name()).isEqualTo("Zone Portuaire");
        assertThat(response.riskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(response.active()).isTrue();
        assertThat(response.createdBy()).isEqualTo(adminId);
        assertThat(response.geometry().path("type").asString()).isEqualTo("Polygon");
    }

    @Test
    void responderOnlyListsActiveZones() throws Exception {
        RescueZone activeZone = RescueZone.builder()
            .id(UUID.randomUUID())
            .name("Zone Active")
            .riskLevel(RiskLevel.LOW)
            .active(true)
            .createdAt(Instant.now())
            .geom(RescueZoneMapper.toPolygon(samplePolygonJson()))
            .build();
        when(rescueZoneRepository.findByActiveOrderByCreatedAtDesc(true)).thenReturn(List.of(activeZone));

        List<RescueZoneResponse> zones = rescueZoneService.listZones(false, null, false);

        assertThat(zones).hasSize(1);
        assertThat(zones.getFirst().name()).isEqualTo("Zone Active");
        verify(rescueZoneRepository).findByActiveOrderByCreatedAtDesc(true);
    }

    @Test
    void responderCannotViewInactiveZoneDetails() throws Exception {
        UUID zoneId = UUID.randomUUID();
        RescueZone inactive = RescueZone.builder()
            .id(zoneId)
            .name("Inactive")
            .riskLevel(RiskLevel.MEDIUM)
            .active(false)
            .geom(RescueZoneMapper.toPolygon(samplePolygonJson()))
            .build();
        when(rescueZoneRepository.findById(zoneId)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> rescueZoneService.getZone(zoneId, false))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatesAndDeactivatesZone() throws Exception {
        UUID zoneId = UUID.randomUUID();
        RescueZone existing = RescueZone.builder()
            .id(zoneId)
            .name("Ancien nom")
            .riskLevel(RiskLevel.LOW)
            .active(true)
            .createdAt(Instant.now())
            .geom(RescueZoneMapper.toPolygon(samplePolygonJson()))
            .build();
        when(rescueZoneRepository.findById(zoneId)).thenReturn(Optional.of(existing));
        when(rescueZoneRepository.save(any(RescueZone.class))).thenAnswer(inv -> inv.getArgument(0));

        RescueZoneResponse updated = rescueZoneService.updateZone(
            zoneId,
            new UpdateRescueZoneRequest("Nouveau nom", RiskLevel.CRITICAL, "Desc", null, null)
        );
        assertThat(updated.name()).isEqualTo("Nouveau nom");
        assertThat(updated.riskLevel()).isEqualTo(RiskLevel.CRITICAL);

        RescueZoneResponse deactivated = rescueZoneService.deactivateZone(zoneId);
        assertThat(deactivated.active()).isFalse();
    }
}
