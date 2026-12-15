package com.krit.flashsale.inventory.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentCompletedEvent(String eventId, Long orderId, String paymentRef) {
    public static final String TYPE = "PaymentCompleted";
}