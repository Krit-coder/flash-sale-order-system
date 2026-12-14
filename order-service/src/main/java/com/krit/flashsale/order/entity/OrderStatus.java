package com.krit.flashsale.order.entity;

public enum OrderStatus {
    PENDING,            // saved, waiting for inventory
    AWAITING_PAYMENT,   // stock reserved, price known, waiting for payment   ← NEW
    CONFIRMED,          // payment succeeded
    REJECTED,           // not enough stock / unknown product
    CANCELLED           // payment failed, stock released
}