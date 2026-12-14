package com.krit.flashsale.inventory.event;

import com.krit.flashsale.inventory.dto.ReservationResult;

import java.time.Instant;
import java.util.UUID;

public record StockReservationFailedEvent(
        String eventId,
        Long orderId,
        String productCode,
        Integer quantity,
        String reason,            // SOLD_OUT, PRODUCT_NOT_FOUND
        Instant occurredAt
) {
    public static final String TYPE = "StockReservationFailed";

    public static StockReservationFailedEvent from(ReservationResult result) {
        return new StockReservationFailedEvent(UUID.randomUUID().toString(), result.orderId(),
                result.productCode(), result.quantity(), result.failureReason(), Instant.now());
    }
}