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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final int BATCH_SIZE = 100;              // matches findTop100...
    private static final long SEND_TIMEOUT_SECONDS = 10;
    private static final long BASE_BACKOFF_MS = 500;
    private static final long MAX_BACKOFF_MS = 30_000;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    // only the single scheduler thread touches these
    private int consecutiveFailures = 0;
    private Instant nextAttemptAt = Instant.EPOCH;

    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:200}")
    public void publishPending() {
        if (Instant.now().isBefore(nextAttemptAt)) {
            return;                                          // backing off after a failure
        }

        // keep draining while full batches come back: a backlog empties at Kafka speed,
        // not at "100 events per 200 ms"
        while (true) {
            List<OutboxEvent> batch = outboxEventRepository.findTop100ByPublishedAtIsNullOrderByIdAsc();
            if (batch.isEmpty()) {
                return;
            }

            List<Long> sentIds = sendBatch(batch);
            if (!sentIds.isEmpty()) {
                outboxEventRepository.markPublished(sentIds);   // ONE update + ONE commit for the batch
            }

            if (sentIds.size() < batch.size()) {
                onFailure(batch.size() - sentIds.size());       // retry the rest after a back-off
                return;
            }
            onSuccess(sentIds.size());

            if (batch.size() < BATCH_SIZE) {
                return;                                         // that was the last of the backlog
            }
        }
    }

    /** Sends every event without waiting in between, then waits for all acknowledgements once. */
    private List<Long> sendBatch(List<OutboxEvent> batch) {
        List<CompletableFuture<?>> acks = new ArrayList<>(batch.size());
        for (OutboxEvent event : batch) {
            acks.add(send(event));
        }
        kafkaTemplate.flush();                                  // push buffered records out now

        List<Long> sentIds = new ArrayList<>(batch.size());
        for (int i = 0; i < batch.size(); i++) {
            OutboxEvent event = batch.get(i);
            try {
                acks.get(i).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                sentIds.add(event.getId());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();             // shutting down: stop, retry next time
                break;
            } catch (Exception e) {
                log.warn("Outbox event {} ({}) not acknowledged: {}",
                        event.getId(), event.getEventType(), e.getMessage());
            }
        }
        return sentIds;
    }

    private CompletableFuture<?> send(OutboxEvent event) {
        try {
            ProducerRecord<String, String> record =
                    new ProducerRecord<>(event.getTopic(), event.getMessageKey(), event.getPayload());
            record.headers().add("eventType", event.getEventType().getBytes(StandardCharsets.UTF_8));
            record.headers().add("eventId", event.getEventId().getBytes(StandardCharsets.UTF_8));
            return kafkaTemplate.send(record);
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);          // e.g. broker unreachable
        }
    }

    private void onSuccess(int count) {
        if (consecutiveFailures > 0) {
            log.info("Kafka reachable again after {} failed attempt(s), outbox publishing resumed",
                    consecutiveFailures);
        }
        consecutiveFailures = 0;
        nextAttemptAt = Instant.EPOCH;
        log.debug("Published {} outbox event(s)", count);
    }

    private void onFailure(int failedCount) {
        consecutiveFailures++;
        // 500 ms * 2^n  ->  1 s, 2 s, 4 s, 8 s, 16 s, then capped at 30 s
        long backoffMs = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * (1L << Math.min(consecutiveFailures, 6)));
        nextAttemptAt = Instant.now().plus(Duration.ofMillis(backoffMs));
        log.warn("{} outbox event(s) not published, attempt {}. Next retry in {} ms",
                failedCount, consecutiveFailures, backoffMs);
    }
}
