package com.resqnow.incident.service;

import com.resqnow.incident.dto.request.UpdateResponderStatusRequest;
import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentResponder;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.exception.InvalidIncidentStateException;
import com.resqnow.incident.kafka.IncidentEventProducer;
import com.resqnow.incident.repository.IncidentDeclineRepository;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
    private IncidentEventProducer incidentEventProducer;

    @InjectMocks
    private IncidentService incidentService;

    @Captor
    private ArgumentCaptor<IncidentResponder> responderCaptor;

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
}
