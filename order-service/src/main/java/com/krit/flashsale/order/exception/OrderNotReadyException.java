package com.krit.flashsale.order.exception;

// The order hasn't reached the state this event expects YET (events from different
// topics arrived out of order). Retryable: the error handler will try again shortly.
public class OrderNotReadyException extends RuntimeException {
    public OrderNotReadyException(Long orderId, String eventType) {
        super("Order " + orderId + " not ready for " + eventType + " yet");
    }
}