package com.krit.flashsale.payment.messaging;

import com.krit.flashsale.payment.config.KafkaTopics;
import com.krit.flashsale.payment.event.StockReservedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryEventsListener {

    private final StockReservedHandler handler;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = KafkaTopics.INVENTORY_EVENTS)
    public void onInventoryEvent(ConsumerRecord<String, String> record) {
        String eventType = header(record, "eventType");

        // payment only cares about StockReserved; StockReservationFailed needs no payment
        if (!StockReservedEvent.TYPE.equals(eventType)) {
            log.debug("Ignoring event type {}", eventType);
            return;
        }

        StockReservedEvent event = jsonMapper.readValue(record.value(), StockReservedEvent.class);
        if (event.eventId() == null || event.orderId() == null
                || event.totalAmount() == null || event.totalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Invalid StockReserved event at offset " + record.offset());
        }
        handler.handle(event);
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header h = record.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }
}