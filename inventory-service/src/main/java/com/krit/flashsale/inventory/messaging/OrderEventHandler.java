package com.krit.flashsale.inventory.messaging;

import com.krit.flashsale.inventory.config.KafkaTopics;
import com.krit.flashsale.inventory.dto.ReservationResult;
import com.krit.flashsale.inventory.event.OrderCreatedEvent;
import com.krit.flashsale.inventory.event.StockReservationFailedEvent;
import com.krit.flashsale.inventory.event.StockReservedEvent;
import com.krit.flashsale.inventory.outbox.OutboxService;
import com.krit.flashsale.inventory.service.ReservationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderEventHandler {

    private final Inbox inbox;
    private final ReservationService reservationService;
    private final OutboxService outboxService;

    // ONE transaction: inbox row + stock change + reservation row + outbox event
    @Transactional
    public void handleOrderCreated(OrderCreatedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), OrderCreatedEvent.TYPE)) {
            log.info("Event {} for order {} already processed, skipping duplicate",
                    event.eventId(), event.orderId());
            return;
        }

        ReservationResult result = reservationService.reserve(
                event.orderId(), event.productCode(), event.quantity());

        if (result.success()) {
            StockReservedEvent reserved = StockReservedEvent.from(result);
            outboxService.enqueue(KafkaTopics.INVENTORY_EVENTS, event.orderId(),
                    StockReservedEvent.TYPE, reserved.eventId(), reserved);
            log.info("Order {}: reserved {} x {} at {}",
                    event.orderId(), event.quantity(), event.productCode(), result.unitPrice());
        } else {
            StockReservationFailedEvent failed = StockReservationFailedEvent.from(result);
            outboxService.enqueue(KafkaTopics.INVENTORY_EVENTS, event.orderId(),
                    StockReservationFailedEvent.TYPE, failed.eventId(), failed);
            log.info("Order {}: reservation failed ({})", event.orderId(), result.failureReason());
        }
    }
}