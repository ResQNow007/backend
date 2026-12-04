package com.resqnow.geolocation.service;

import com.resqnow.geolocation.dto.response.NearbyResponderResponse;
import com.resqnow.geolocation.dto.response.NearbyRespondersResponse;
import com.resqnow.geolocation.entity.DispatchedIncident;
import com.resqnow.geolocation.repository.DispatchedIncidentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentDispatchServiceTest {

    @Mock
    private GeolocationService geolocationService;

    @Mock
    private DispatchedIncidentRepository dispatchedIncidentRepository;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    @InjectMocks
    private IncidentDispatchService dispatchService;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    @Test
    void dispatchesCanonicalEventEnvelopeToNearbyResponders() {
        UUID incidentId = UUID.randomUUID();
        UUID creatorId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();

        when(dispatchedIncidentRepository.existsById(incidentId)).thenReturn(false);
        when(geolocationService.findRespondersWithProgressiveRadiusExcluding(48.85, 2.35, creatorId))
            .thenReturn(new NearbyRespondersResponse(
                3d,
                List.of(new NearbyResponderResponse(responderId, 1200d, 48.86, 2.36))
            ));

        dispatchService.dispatchForIncident(incidentId, creatorId, "Accident grave", 48.85, 2.35);

        verify(dispatchedIncidentRepository).save(any(DispatchedIncident.class));
        verify(kafkaTemplate).send(eq("notifications.events"), eq(incidentId.toString()), payloadCaptor.capture());

        @SuppressWarnings("unchecked")
        Map<String, Object> envelope = (Map<String, Object>) payloadCaptor.getValue();
        assertThat(envelope.get("event_id")).isEqualTo("dispatch-" + incidentId);
        assertThat(envelope.get("event_type")).isEqualTo("incident.nearby");
        assertThat(envelope.get("producer")).isEqualTo("geolocation-service");

        @SuppressWarnings("unchecked")
        Map<String, Object> target = (Map<String, Object>) envelope.get("target");
        assertThat(target.get("type")).isEqualTo("RESPONDER");
        assertThat(target.get("responder_ids")).isEqualTo(List.of(responderId.toString()));

        verify(kafkaTemplate).send(eq("incident-dispatch-results"), eq(incidentId.toString()), any());
    }

    @Test
    void skipsAlreadyDispatchedIncidentForIdempotence() {
        UUID incidentId = UUID.randomUUID();
        when(dispatchedIncidentRepository.existsById(incidentId)).thenReturn(true);

        dispatchService.dispatchForIncident(incidentId, UUID.randomUUID(), "SOS", 48.85, 2.35);

        verify(geolocationService, never()).findRespondersWithProgressiveRadiusExcluding(any(Double.class), any(Double.class), any());
        verify(kafkaTemplate, never()).send(any(), any(), any());
    }
}
