package com.krit.flashsale.inventory.event;

import com.krit.flashsale.inventory.dto.ReservationResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record StockReservedEvent(
        String eventId,
        Long orderId,
        String productCode,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal totalAmount,
        Instant occurredAt
) {
    public static final String TYPE = "StockReserved";

    public static StockReservedEvent from(ReservationResult result) {
        return new StockReservedEvent(UUID.randomUUID().toString(), result.orderId(),
                result.productCode(), result.quantity(), result.unitPrice(), result.totalAmount(),
                Instant.now());
    }
}