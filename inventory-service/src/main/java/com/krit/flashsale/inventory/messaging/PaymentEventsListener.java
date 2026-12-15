package com.krit.flashsale.inventory.messaging;

import com.krit.flashsale.inventory.config.KafkaTopics;
import com.krit.flashsale.inventory.event.PaymentCompletedEvent;
import com.krit.flashsale.inventory.event.PaymentFailedEvent;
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
public class PaymentEventsListener {

    private final PaymentEventHandler handler;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = KafkaTopics.PAYMENT_EVENTS)
    public void onPaymentEvent(ConsumerRecord<String, String> record) {
        String eventType = header(record, "eventType");

        if (PaymentCompletedEvent.TYPE.equals(eventType)) {
            PaymentCompletedEvent event = jsonMapper.readValue(record.value(), PaymentCompletedEvent.class);
            require(event.eventId() != null && event.orderId() != null, record);
            handler.handlePaymentCompleted(event);

        } else if (PaymentFailedEvent.TYPE.equals(eventType)) {
            PaymentFailedEvent event = jsonMapper.readValue(record.value(), PaymentFailedEvent.class);
            require(event.eventId() != null && event.orderId() != null, record);
            handler.handlePaymentFailed(event);

        } else {
            log.debug("Ignoring event type {}", eventType);
        }
    }

    private static void require(boolean valid, ConsumerRecord<String, String> record) {
        if (!valid) {
            throw new IllegalArgumentException("Invalid payment event at offset " + record.offset());
        }
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header h = record.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }
}