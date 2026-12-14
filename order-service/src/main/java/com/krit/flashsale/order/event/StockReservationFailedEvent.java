package com.krit.flashsale.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record StockReservationFailedEvent(
        String eventId,
        Long orderId,
        String productCode,
        Integer quantity,
        String reason,
        Instant occurredAt
) {
    public static final String TYPE = "StockReservationFailed";
}