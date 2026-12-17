package com.krit.flashsale.order.messaging;

import com.krit.flashsale.order.dto.OrderResponse;
import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.entity.OrderStatus;
import com.krit.flashsale.order.event.StockReservationFailedEvent;
import com.krit.flashsale.order.event.StockReservedEvent;
import com.krit.flashsale.order.live.OrderChanged;
import com.krit.flashsale.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryEventHandler {

    private final Inbox inbox;
    private final OrderRepository orderRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void handleStockReserved(StockReservedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), StockReservedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        Order order = findOrder(event.orderId());
        if (order.getStatus() != OrderStatus.PENDING) {
            log.warn("Order {} is {}, ignoring StockReserved", order.getId(), order.getStatus());
            return;
        }
        order.markStockReserved(event.unitPrice(), event.totalAmount());   // dirty checking saves it
        eventPublisher.publishEvent(new OrderChanged(OrderResponse.from(order)));
        log.info("Order {} → AWAITING_PAYMENT (total {})", order.getOrderNumber(), event.totalAmount());
    }

    @Transactional
    public void handleStockReservationFailed(StockReservationFailedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), StockReservationFailedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        Order order = findOrder(event.orderId());
        if (order.getStatus() != OrderStatus.PENDING) {
            log.warn("Order {} is {}, ignoring StockReservationFailed", order.getId(), order.getStatus());
            return;
        }
        order.reject(event.reason());
        eventPublisher.publishEvent(new OrderChanged(OrderResponse.from(order)));
        log.info("Order {} → REJECTED ({})", order.getOrderNumber(), event.reason());
    }

    private Order findOrder(Long orderId) {
        // The order was committed BEFORE its OrderCreated event existed (outbox),
        // so a missing order means a broken event: a permanent error, so DLT.
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown order " + orderId));
    }
}