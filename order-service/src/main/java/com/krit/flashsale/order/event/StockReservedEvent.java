package com.krit.flashsale.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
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
}