package com.krit.flashsale.order.messaging;

import com.krit.flashsale.order.config.KafkaTopics;
import com.krit.flashsale.order.event.StockReservationFailedEvent;
import com.krit.flashsale.order.event.StockReservedEvent;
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
public class InventoryEventsListener {

    private final InventoryEventHandler handler;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = KafkaTopics.INVENTORY_EVENTS)
    public void onInventoryEvent(ConsumerRecord<String, String> record) {
        String eventType = header(record, "eventType");
        log.debug("Received {} (key={}, partition={}, offset={})",
                eventType, record.key(), record.partition(), record.offset());

        if (StockReservedEvent.TYPE.equals(eventType)) {
            StockReservedEvent event = jsonMapper.readValue(record.value(), StockReservedEvent.class);
            require(event.eventId() != null && event.orderId() != null
                    && event.unitPrice() != null && event.totalAmount() != null, record);
            handler.handleStockReserved(event);

        } else if (StockReservationFailedEvent.TYPE.equals(eventType)) {
            StockReservationFailedEvent event =
                    jsonMapper.readValue(record.value(), StockReservationFailedEvent.class);
            require(event.eventId() != null && event.orderId() != null, record);
            handler.handleStockReservationFailed(event);

        } else {
            log.debug("Ignoring event type {}", eventType);
        }
    }

    private static void require(boolean valid, ConsumerRecord<String, String> record) {
        if (!valid) {
            throw new IllegalArgumentException("Invalid inventory event at offset " + record.offset());
        }
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header h = record.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }
}