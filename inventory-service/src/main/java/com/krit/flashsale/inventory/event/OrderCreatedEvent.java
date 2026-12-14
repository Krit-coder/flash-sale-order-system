package com.krit.flashsale.inventory.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)   // tolerant reader: ignore fields we don't need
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
}