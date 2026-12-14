package com.krit.flashsale.order.event;

import com.krit.flashsale.order.entity.Order;

import java.time.Instant;
import java.util.UUID;

public record OrderCreatedEvent(
        String eventId,
        Long orderId,
        String orderNumber,
        Long userId,
        String productCode,
        Integer quantity,
        Instant occurredAt
) {
    public static final String TYPE = "OrderCreated";

    public static OrderCreatedEvent from(Order order) {
        return new OrderCreatedEvent(
                UUID.randomUUID().toString(),
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getProductCode(),
                order.getQuantity(),
                Instant.now()
        );
    }
}