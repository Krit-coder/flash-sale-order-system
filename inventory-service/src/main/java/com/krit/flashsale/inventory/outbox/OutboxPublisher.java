package com.krit.flashsale.inventory.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final long BASE_BACKOFF_MS = 500;
    private static final long MAX_BACKOFF_MS = 30_000;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    // Only the single scheduler thread touches these, so no synchronization is needed
    private int consecutiveFailures = 0;
    private Instant nextAttemptAt = Instant.EPOCH;

    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:200}")
    public void publishPending() {
        if (Instant.now().isBefore(nextAttemptAt)) {
            return;                                        // backing off: skip this run
        }

        List<OutboxEvent> batch = outboxEventRepository.findTop100ByPublishedAtIsNullOrderByIdAsc();

        for (OutboxEvent event : batch) {
            try {
                ProducerRecord<String, String> record =
                        new ProducerRecord<>(event.getTopic(), event.getMessageKey(), event.getPayload());
                record.headers().add("eventType", event.getEventType().getBytes(StandardCharsets.UTF_8));
                record.headers().add("eventId", event.getEventId().getBytes(StandardCharsets.UTF_8));

                kafkaTemplate.send(record).get(10, TimeUnit.SECONDS);
                outboxEventRepository.markPublished(event.getId());
                log.info("Published {} for order {} to {}",
                        event.getEventType(), event.getAggregateId(), event.getTopic());

                onSuccess();

            } catch (Exception e) {
                onFailure(event, e);
                break;                                     // keep order: retry this same event first
            }
        }
    }

    private void onSuccess() {
        if (consecutiveFailures > 0) {
            log.info("Kafka reachable again after {} failed attempt(s), outbox publishing resumed",
                    consecutiveFailures);
        }
        consecutiveFailures = 0;
        nextAttemptAt = Instant.EPOCH;
    }

    private void onFailure(OutboxEvent event, Exception e) {
        consecutiveFailures++;
        // 500 ms * 2^n  ->  1 s, 2 s, 4 s, 8 s, 16 s, then capped at 30 s
        long backoffMs = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * (1L << Math.min(consecutiveFailures, 6)));
        nextAttemptAt = Instant.now().plus(Duration.ofMillis(backoffMs));

        log.warn("Outbox publish failed for event {} ({}), attempt {}: {}. Next retry in {} ms",
                event.getId(), event.getEventType(), consecutiveFailures, e.getMessage(), backoffMs);
    }
}