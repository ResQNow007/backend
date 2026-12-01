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
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> events = outboxEventRepository.findTop50ByPublishedFalseOrderByCreatedAtAsc();
        if (events.isEmpty()) {
            return;
        }

        Instant now = Instant.now();
        for (OutboxEvent event : events) {
            kafkaTemplate.send(
                KafkaTopicConfig.TOPIC_INCIDENT_EVENTS,
                event.getAggregateId().toString(),
                event.getPayload()
            );
            event.setPublished(true);
            event.setPublishedAt(now);
            log.info("Published outbox event {} ({}) for aggregate {}",
                event.getId(), event.getEventType(), event.getAggregateId());
        }
        outboxEventRepository.saveAll(events);
    }
}
