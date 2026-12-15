package com.krit.flashsale.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentCompletedEvent(String eventId, Long orderId, String paymentRef, BigDecimal amount) {
    public static final String TYPE = "PaymentCompleted";
}