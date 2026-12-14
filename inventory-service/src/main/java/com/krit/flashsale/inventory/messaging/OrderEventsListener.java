package com.krit.flashsale.inventory.messaging;

import com.krit.flashsale.inventory.config.KafkaTopics;
import com.krit.flashsale.inventory.event.OrderCreatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventsListener {

    private final OrderEventHandler handler;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = KafkaTopics.ORDER_EVENTS)
    public void onOrderEvent(ConsumerRecord<String, String> record) {
        String eventType = header(record, "eventType");
        log.debug("Received {} (key={}, partition={}, offset={})",
                eventType, record.key(), record.partition(), record.offset());

        if (OrderCreatedEvent.TYPE.equals(eventType)) {
            OrderCreatedEvent event = jsonMapper.readValue(record.value(), OrderCreatedEvent.class);
            validate(event);
            handler.handleOrderCreated(event);
        } else {
            log.debug("Ignoring event type {}", eventType);   // not interested in other types
        }
    }

    private static void validate(OrderCreatedEvent event) {
        if (event.eventId() == null || event.orderId() == null
                || event.productCode() == null || event.quantity() == null || event.quantity() <= 0) {
            // permanent problem: retrying won't help, so the error handler sends it to the DLT
            throw new IllegalArgumentException("Invalid OrderCreated event: " + event);
        }
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header h = record.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }
}