package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.CreateIncidentRequest;
import com.resqnow.incident.dto.request.UpdateResponderStatusRequest;
import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.entity.OutboxEvent;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.exception.InvalidIncidentStateException;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.repository.IncidentDeclineRepository;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import com.resqnow.incident.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentServiceTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private IncidentResponderRepository responderRepository;

    @Mock
    private IncidentDeclineRepository declineRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private IncidentService incidentService;

    @Captor
    private ArgumentCaptor<IncidentResponder> responderCaptor;

    @Captor
    private ArgumentCaptor<OutboxEvent> outboxEventCaptor;

    @Test
    void acceptsAnotherResponderWithoutClosingTheIncident() {
        UUID incidentId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();
        Incident incident = Incident.builder().id(incidentId).status(IncidentStatus.SEARCHING).build();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(declineRepository.existsByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(false);
        when(responderRepository.existsByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(false);
        when(responderRepository.save(any(IncidentResponder.class))).thenAnswer(invocation -> invocation.getArgument(0));

        IncidentResponderResponse response = incidentService.accept(incidentId, responderId);

        assertThat(response.responderId()).isEqualTo(responderId);
        assertThat(response.status()).isEqualTo(ResponderStatus.ACCEPTED);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.IN_PROGRESS);
        verify(responderRepository).save(responderCaptor.capture());
        assertThat(responderCaptor.getValue().getAcceptedAt()).isNotNull();
    }

    @Test
    void refusesAcceptanceForResolvedIncident() {
        UUID incidentId = UUID.randomUUID();
        Incident incident = Incident.builder().id(incidentId).status(IncidentStatus.RESOLVED).build();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));

        assertThatThrownBy(() -> incidentService.accept(incidentId, UUID.randomUUID()))
            .isInstanceOf(InvalidIncidentStateException.class)
            .hasMessageContaining("no longer accepts participants");
    }

    @Test
    void allowsAResponderToMoveFromAcceptedToEnRoute() {
        UUID incidentId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();
        Incident incident = Incident.builder().id(incidentId).status(IncidentStatus.IN_PROGRESS).build();
        IncidentResponder responder = IncidentResponder.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .status(ResponderStatus.ACCEPTED)
            .build();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.findByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(Optional.of(responder));

        IncidentResponderResponse response = incidentService.updateResponderStatus(
            incidentId, responderId, new UpdateResponderStatusRequest(ResponderStatus.EN_ROUTE)
        );

        assertThat(response.status()).isEqualTo(ResponderStatus.EN_ROUTE);
        assertThat(responder.getStatus()).isEqualTo(ResponderStatus.EN_ROUTE);
        verify(responderRepository).findByIncidentIdAndResponderId(eq(incidentId), eq(responderId));
    }

    @Test
    void savesOutboxEventWhenCreatingIncident() {
        UUID userId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        when(incidentRepository.save(any(Incident.class))).thenAnswer(invocation -> {
            Incident saved = invocation.getArgument(0);
            saved.setId(incidentId);
            return saved;
        });
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"type\":\"INCIDENT_CREATED\"}");

        IncidentResponse response = incidentService.createIncident(
            userId, new CreateIncidentRequest("Medical emergency", 33.5731, -7.5898)
        );

        assertThat(response.id()).isEqualTo(incidentId);
        verify(outboxEventRepository).save(outboxEventCaptor.capture());
        OutboxEvent event = outboxEventCaptor.getValue();
        assertThat(event.getAggregateType()).isEqualTo("INCIDENT");
        assertThat(event.getAggregateId()).isEqualTo(incidentId);
        assertThat(event.getEventType()).isEqualTo("INCIDENT_CREATED");
        assertThat(event.getPayload()).isEqualTo("{\"type\":\"INCIDENT_CREATED\"}");
        assertThat(event.isPublished()).isFalse();
    }

    @Test
    void savesOutboxEventWhenResolvingIncident() {
        UUID incidentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Incident incident = Incident.builder()
            .id(incidentId)
            .userId(ownerId)
            .status(IncidentStatus.IN_PROGRESS)
            .build();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.existsByIncidentIdAndResponderId(incidentId, ownerId)).thenReturn(false);
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"type\":\"INCIDENT_RESOLVED\"}");

        IncidentResponse response = incidentService.resolve(incidentId, new CurrentUser(ownerId, false));

        assertThat(response.status()).isEqualTo(IncidentStatus.RESOLVED);
        verify(outboxEventRepository).save(outboxEventCaptor.capture());
        OutboxEvent event = outboxEventCaptor.getValue();
        assertThat(event.getAggregateType()).isEqualTo("INCIDENT");
        assertThat(event.getAggregateId()).isEqualTo(incidentId);
        assertThat(event.getEventType()).isEqualTo("INCIDENT_RESOLVED");
        assertThat(event.getPayload()).isEqualTo("{\"type\":\"INCIDENT_RESOLVED\"}");
        assertThat(event.isPublished()).isFalse();
    }
}
