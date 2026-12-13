package com.krit.flashsale.order.entity;

public enum OrderStatus {
    PENDING,    // order saved, waiting for stock reservation
    CONFIRMED,  // stock reserved and payment succeeded
    REJECTED,   // not enough stock (sold out)
    CANCELLED   // payment failed, stock released (compensation)
}