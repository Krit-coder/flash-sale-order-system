package com.krit.flashsale.inventory.entity;

public enum ReservationStatus {
    RESERVED,   // stock held for an order, waiting for payment
    COMMITTED,  // payment succeeded: stock permanently sold
    RELEASED    // payment failed: stock returned to available (compensation)
}