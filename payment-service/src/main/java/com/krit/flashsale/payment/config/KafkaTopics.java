package com.krit.flashsale.payment.config;

public final class KafkaTopics {
    public static final String INVENTORY_EVENTS = "inventory-events";
    public static final String PAYMENT_EVENTS = "payment-events";
    public static final String INVENTORY_EVENTS_DLT = "inventory-events.payment-service.dlt";

    private KafkaTopics() {}
}