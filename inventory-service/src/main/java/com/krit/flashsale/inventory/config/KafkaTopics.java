package com.krit.flashsale.inventory.config;

public final class KafkaTopics {
    public static final String ORDER_EVENTS = "order-events";
    public static final String INVENTORY_EVENTS = "inventory-events";
    public static final String PAYMENT_EVENTS = "payment-events";

    public static final String ORDER_EVENTS_DLT = "order-events.inventory-service.dlt";
    public static final String PAYMENT_EVENTS_DLT = "payment-events.inventory-service.dlt";

    private KafkaTopics() {}
}