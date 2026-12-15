package com.krit.flashsale.inventory.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentFailedEvent(String eventId, Long orderId, String reason) {
    public static final String TYPE = "PaymentFailed";
}