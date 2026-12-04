package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.CreateIncidentRequest;
import com.resqnow.incident.dto.request.UpdateResponderStatusRequest;
import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.dto.response.IncidentTrackingResponse;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.entity.OutboxEvent;
import com.resqnow.incident.entity.RescueZone;
import com.resqnow.incident.entity.ResponderMission;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.exception.InvalidIncidentStateException;
import com.resqnow.incident.exception.UnauthorizedOperationException;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.realtime.RealtimeWebSocketHandler;
import com.resqnow.incident.repository.IncidentDeclineRepository;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import com.resqnow.incident.repository.OutboxEventRepository;
import com.resqnow.incident.repository.RescueZoneRepository;
import com.resqnow.incident.repository.ResponderMissionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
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
    private ResponderMissionRepository missionRepository;

    @Mock
    private RescueZoneRepository rescueZoneRepository;

    @Mock
    private RealtimeWebSocketHandler webSocketHandler;

    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private IncidentService incidentService;

    @Captor
    private ArgumentCaptor<IncidentResponder> responderCaptor;

    @Captor
    private ArgumentCaptor<ResponderMission> missionCaptor;

    @Captor
    private ArgumentCaptor<OutboxEvent> outboxEventCaptor;

    @Test
    void acceptsAnotherResponderWithoutClosingTheIncidentAndCreatesMission() {
        UUID incidentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();
        Incident incident = Incident.builder()
            .id(incidentId)
            .userId(ownerId)
            .status(IncidentStatus.SEARCHING)
            .build();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(declineRepository.existsByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(false);
        when(responderRepository.existsByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(false);
        when(responderRepository.save(any(IncidentResponder.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"event_type\":\"responder.accepted\"}");

        IncidentResponderResponse response = incidentService.accept(incidentId, responderId);

        assertThat(response.responderId()).isEqualTo(responderId);
        assertThat(response.status()).isEqualTo(ResponderStatus.ACCEPTED);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.IN_PROGRESS);
        verify(responderRepository).save(responderCaptor.capture());
        assertThat(responderCaptor.getValue().getAcceptedAt()).isNotNull();

        verify(missionRepository).save(missionCaptor.capture());
        assertThat(missionCaptor.getValue().getIncidentId()).isEqualTo(incidentId);
        assertThat(missionCaptor.getValue().getResponderId()).isEqualTo(responderId);

        verify(outboxEventRepository).save(outboxEventCaptor.capture());
        assertThat(outboxEventCaptor.getValue().getTopic()).isEqualTo("notifications.events");
        assertThat(outboxEventCaptor.getValue().getEventType()).isEqualTo("responder.accepted");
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
        UUID ownerId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();
        Incident incident = Incident.builder().id(incidentId).userId(ownerId).status(IncidentStatus.IN_PROGRESS).build();
        IncidentResponder responder = IncidentResponder.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .status(ResponderStatus.ACCEPTED)
            .build();
        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.findByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(Optional.of(responder));
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"event_type\":\"responder.en_route\"}");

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
        when(responderRepository.findByIncidentIdOrderByAcceptedAtAsc(incidentId)).thenReturn(List.of());
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"type\":\"INCIDENT_RESOLVED\"}");

        IncidentResponse response = incidentService.resolve(incidentId, new CurrentUser(ownerId, false));

        assertThat(response.status()).isEqualTo(IncidentStatus.RESOLVED);
        verify(outboxEventRepository, atLeastOnce()).save(outboxEventCaptor.capture());
        OutboxEvent event = outboxEventCaptor.getAllValues().getFirst();
        assertThat(event.getAggregateType()).isEqualTo("INCIDENT");
        assertThat(event.getAggregateId()).isEqualTo(incidentId);
        assertThat(event.getEventType()).isEqualTo("INCIDENT_RESOLVED");
        assertThat(event.getPayload()).isEqualTo("{\"type\":\"INCIDENT_RESOLVED\"}");
        assertThat(event.isPublished()).isFalse();
    }

    @Test
    void rejectsUnauthorizedUserFromSecurityPerimeterAndTracking() {
        UUID incidentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Incident incident = Incident.builder()
            .id(incidentId)
            .userId(ownerId)
            .status(IncidentStatus.SEARCHING)
            .build();
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.existsByIncidentIdAndResponderId(incidentId, strangerId)).thenReturn(false);

        CurrentUser stranger = new CurrentUser(strangerId, false);

        assertThatThrownBy(() -> incidentService.getSecurityPerimeter(incidentId, 500d, stranger))
            .isInstanceOf(UnauthorizedOperationException.class);
        assertThatThrownBy(() -> incidentService.getTracking(incidentId, stranger))
            .isInstanceOf(UnauthorizedOperationException.class);
    }

    @Test
    void allowsOwnerToReadTrackingSnapshot() {
        UUID incidentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Incident incident = Incident.builder()
            .id(incidentId)
            .userId(ownerId)
            .status(IncidentStatus.IN_PROGRESS)
            .build();
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.existsByIncidentIdAndResponderId(incidentId, ownerId)).thenReturn(false);
        when(responderRepository.findByIncidentIdOrderByAcceptedAtAsc(incidentId)).thenReturn(List.of());
        when(missionRepository.findByIncidentId(incidentId)).thenReturn(List.of());

        IncidentTrackingResponse tracking = incidentService.getTracking(incidentId, new CurrentUser(ownerId, false));
        assertThat(tracking.incidentId()).isEqualTo(incidentId);
        assertThat(tracking.responders()).isEmpty();
    }

    @Test
    void revertsIncidentToSearchingWhenLastResponderWithdraws() {
        UUID incidentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();
        Incident incident = Incident.builder()
            .id(incidentId)
            .userId(ownerId)
            .status(IncidentStatus.IN_PROGRESS)
            .build();
        IncidentResponder responder = IncidentResponder.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .status(ResponderStatus.EN_ROUTE)
            .build();

        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.findByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(Optional.of(responder));
        when(responderRepository.existsByIncidentIdAndStatusNotAndResponderIdNot(
            incidentId, ResponderStatus.WITHDRAWN, responderId
        )).thenReturn(false);
        when(missionRepository.findByResponderIdAndIncidentIdAndCompletedAtIsNull(responderId, incidentId))
            .thenReturn(Optional.empty());
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"event_type\":\"responder.withdrawn\"}");

        IncidentResponderResponse response = incidentService.updateResponderStatus(
            incidentId, responderId, new UpdateResponderStatusRequest(ResponderStatus.WITHDRAWN)
        );

        assertThat(response.status()).isEqualTo(ResponderStatus.WITHDRAWN);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.SEARCHING);
        verify(webSocketHandler).broadcastIncidentUpdated(
            eq(incidentId),
            eq(IncidentStatus.SEARCHING),
            any(),
            any(),
            eq(responderId),
            eq(ResponderStatus.WITHDRAWN)
        );
    }

    @Test
    void keepsIncidentInProgressWhenAnotherActiveResponderRemainsAfterWithdrawal() {
        UUID incidentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID responderId = UUID.randomUUID();
        Incident incident = Incident.builder()
            .id(incidentId)
            .userId(ownerId)
            .status(IncidentStatus.IN_PROGRESS)
            .build();
        IncidentResponder responder = IncidentResponder.builder()
            .incidentId(incidentId)
            .responderId(responderId)
            .status(ResponderStatus.ACCEPTED)
            .build();

        when(incidentRepository.findByIdForUpdate(incidentId)).thenReturn(Optional.of(incident));
        when(responderRepository.findByIncidentIdAndResponderId(incidentId, responderId)).thenReturn(Optional.of(responder));
        when(responderRepository.existsByIncidentIdAndStatusNotAndResponderIdNot(
            incidentId, ResponderStatus.WITHDRAWN, responderId
        )).thenReturn(true);
        when(missionRepository.findByResponderIdAndIncidentIdAndCompletedAtIsNull(responderId, incidentId))
            .thenReturn(Optional.empty());
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"event_type\":\"responder.withdrawn\"}");

        incidentService.updateResponderStatus(
            incidentId, responderId, new UpdateResponderStatusRequest(ResponderStatus.WITHDRAWN)
        );

        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.IN_PROGRESS);
    }

    @Test
    void returnsResponderInterventionsWithParticipationStatus() {
        UUID responderId = UUID.randomUUID();
        UUID resolvedIncidentId = UUID.randomUUID();
        UUID withdrawnIncidentId = UUID.randomUUID();
        Incident resolvedIncident = Incident.builder()
            .id(resolvedIncidentId)
            .userId(UUID.randomUUID())
            .status(IncidentStatus.RESOLVED)
            .build();
        Incident withdrawnIncident = Incident.builder()
            .id(withdrawnIncidentId)
            .userId(UUID.randomUUID())
            .status(IncidentStatus.SEARCHING)
            .build();

        when(responderRepository.findByResponderId(responderId)).thenReturn(List.of(
            IncidentResponder.builder().incidentId(resolvedIncidentId).responderId(responderId).status(ResponderStatus.ARRIVED).build(),
            IncidentResponder.builder().incidentId(withdrawnIncidentId).responderId(responderId).status(ResponderStatus.WITHDRAWN).build()
        ));
        when(incidentRepository.findIncidentsByResponderIdOrderByCreatedAtDesc(responderId))
            .thenReturn(List.of(withdrawnIncident, resolvedIncident));

        List<IncidentResponse> interventions = incidentService.getMyInterventions(responderId);

        assertThat(interventions).hasSize(2);
        assertThat(interventions.get(0).id()).isEqualTo(withdrawnIncidentId);
        assertThat(interventions.get(0).myResponderStatus()).isEqualTo(ResponderStatus.WITHDRAWN);
        assertThat(interventions.get(1).id()).isEqualTo(resolvedIncidentId);
        assertThat(interventions.get(1).myResponderStatus()).isEqualTo(ResponderStatus.ARRIVED);
    }

    @Test
    void selectsHighestRiskZoneWhenMultipleZonesContainIncident() {
        UUID userId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID lowZoneId = UUID.randomUUID();
        UUID criticalZoneId = UUID.randomUUID();

        RescueZone lowZone = RescueZone.builder()
            .id(lowZoneId)
            .name("Quartier Sud")
            .riskLevel(RiskLevel.LOW)
            .active(true)
            .build();
        RescueZone criticalZone = RescueZone.builder()
            .id(criticalZoneId)
            .name("Zone Chimique")
            .riskLevel(RiskLevel.CRITICAL)
            .active(true)
            .build();

        when(rescueZoneRepository.findActiveZonesContainingPoint(33.5731, -7.5898))
            .thenReturn(List.of(lowZone, criticalZone));
        when(incidentRepository.save(any(Incident.class))).thenAnswer(inv -> {
            Incident saved = inv.getArgument(0);
            saved.setId(incidentId);
            return saved;
        });
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"type\":\"INCIDENT_CREATED\"}");

        IncidentResponse response = incidentService.createIncident(
            userId, new CreateIncidentRequest("Fuite gaz", 33.5731, -7.5898)
        );

        assertThat(response.rescueZoneId()).isEqualTo(criticalZoneId);
        assertThat(response.rescueZoneName()).isEqualTo("Zone Chimique");
        assertThat(response.zoneRiskLevel()).isEqualTo(RiskLevel.CRITICAL);
        assertThat(response.matchedZonesCount()).isEqualTo(2);
        assertThat(response.matchedRescueZones()).hasSize(2);
    }
}
