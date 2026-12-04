package com.resqnow.incident.kafka;

import com.resqnow.incident.entity.OutboxEvent;
import com.resqnow.incident.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private static final long SEND_TIMEOUT_SECONDS = 5L;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> events = outboxEventRepository.claimPendingEvents();
        if (events.isEmpty()) {
            return;
        }

        List<OutboxEvent> confirmed = new ArrayList<>();
        Instant now = Instant.now();

        for (OutboxEvent event : events) {
            String targetTopic = (event.getTopic() != null && !event.getTopic().isBlank())
                ? event.getTopic()
                : KafkaTopicConfig.TOPIC_INCIDENT_EVENTS;
            try {
                kafkaTemplate.send(
                    targetTopic,
                    event.getAggregateId().toString(),
                    event.getPayload()
                ).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);

                event.setPublished(true);
                event.setPublishedAt(now);
                confirmed.add(event);
                log.info("Published outbox event {} ({}) to topic {} for aggregate {}",
                    event.getId(), event.getEventType(), targetTopic, event.getAggregateId());
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("Interrupted while publishing outbox event {}", event.getId(), ie);
                break;
            } catch (Exception ex) {
                log.error("Failed to publish outbox event {} to topic {}; will retry",
                    event.getId(), targetTopic, ex);
            }
        }

        if (!confirmed.isEmpty()) {
            outboxEventRepository.saveAll(confirmed);
        }
    }
}
