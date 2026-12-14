package com.krit.flashsale.inventory.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    // MANDATORY: must join the caller's transaction, and fails if there is none
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String topic, Long aggregateId, String eventType, String eventId, Object event) {
        String payload = jsonMapper.writeValueAsString(event);
        outboxEventRepository.save(OutboxEvent.of(
                eventId, aggregateId, eventType, topic, String.valueOf(aggregateId), payload));
    }
}