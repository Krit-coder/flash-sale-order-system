package com.krit.flashsale.payment.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record StockReservedEvent(
        String eventId,
        Long orderId,
        BigDecimal totalAmount      // the only business field payment needs
) {
    public static final String TYPE = "StockReserved";
}