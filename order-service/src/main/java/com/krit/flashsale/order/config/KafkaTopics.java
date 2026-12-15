package com.krit.flashsale.order.config;

public final class KafkaTopics {
    public static final String ORDER_EVENTS = "order-events";
    public static final String INVENTORY_EVENTS = "inventory-events";
    public static final String PAYMENT_EVENTS = "payment-events";

    public static final String INVENTORY_EVENTS_DLT = "inventory-events.order-service.dlt";
    public static final String PAYMENT_EVENTS_DLT = "payment-events.order-service.dlt";

    private KafkaTopics() {}
}