package com.resqnow.incident.kafka;

import com.resqnow.incident.entity.OutboxEvent;
import com.resqnow.incident.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    @InjectMocks
    private OutboxRelay outboxRelay;

    @Test
    void marksEventPublishedOnlyWhenBrokerConfirms() {
        UUID aggregateId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
            .id(UUID.randomUUID())
            .aggregateType("INCIDENT")
            .aggregateId(aggregateId)
            .eventType("INCIDENT_CREATED")
            .topic("incident-events")
            .payload("{}")
            .published(false)
            .build();

        when(outboxEventRepository.claimPendingEvents()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, Object>> future = CompletableFuture.completedFuture(null);
        when(kafkaTemplate.send("incident-events", aggregateId.toString(), "{}")).thenReturn(future);

        outboxRelay.publishPendingEvents();

        assertThat(event.isPublished()).isTrue();
        assertThat(event.getPublishedAt()).isNotNull();
        verify(outboxEventRepository).saveAll(List.of(event));
    }

    @Test
    void keepsEventUnpublishedWhenKafkaSendFails() {
        UUID aggregateId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
            .id(UUID.randomUUID())
            .aggregateType("INCIDENT")
            .aggregateId(aggregateId)
            .eventType("INCIDENT_CREATED")
            .topic("incident-events")
            .payload("{}")
            .published(false)
            .build();

        when(outboxEventRepository.claimPendingEvents()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, Object>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new RuntimeException("Broker unavailable"));
        when(kafkaTemplate.send("incident-events", aggregateId.toString(), "{}")).thenReturn(failed);

        outboxRelay.publishPendingEvents();

        assertThat(event.isPublished()).isFalse();
        assertThat(event.getPublishedAt()).isNull();
        verify(outboxEventRepository, never()).saveAll(any());
    }
}
