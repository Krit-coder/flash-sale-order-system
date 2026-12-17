package com.krit.flashsale.order.messaging;

import com.krit.flashsale.order.dto.OrderResponse;
import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.event.PaymentCompletedEvent;
import com.krit.flashsale.order.event.PaymentFailedEvent;
import com.krit.flashsale.order.exception.OrderNotReadyException;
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
public class PaymentEventHandler {

    private final Inbox inbox;
    private final OrderRepository orderRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void handlePaymentCompleted(PaymentCompletedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), PaymentCompletedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        Order order = findOrder(event.orderId());

        switch (order.getStatus()) {
            case AWAITING_PAYMENT -> {
                order.confirm();
                eventPublisher.publishEvent(new OrderChanged(OrderResponse.from(order)));
                log.info("Order {} → CONFIRMED (payment {})", order.getOrderNumber(), event.paymentRef());
            }
            // StockReserved not applied yet: roll back (incl. inbox row) and retry shortly
            case PENDING -> throw new OrderNotReadyException(order.getId(), PaymentCompletedEvent.TYPE);
            default -> log.warn("Order {} is {}, ignoring PaymentCompleted",
                    order.getId(), order.getStatus());
        }
    }

    @Transactional
    public void handlePaymentFailed(PaymentFailedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), PaymentFailedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        Order order = findOrder(event.orderId());

        switch (order.getStatus()) {
            case AWAITING_PAYMENT -> {
                order.cancel(event.reason());
                eventPublisher.publishEvent(new OrderChanged(OrderResponse.from(order)));
                log.info("Order {} → CANCELLED ({})", order.getOrderNumber(), event.reason());
            }
            case PENDING -> throw new OrderNotReadyException(order.getId(), PaymentFailedEvent.TYPE);
            default -> log.warn("Order {} is {}, ignoring PaymentFailed",
                    order.getId(), order.getStatus());
        }
    }

    private Order findOrder(Long orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown order " + orderId));
    }
}