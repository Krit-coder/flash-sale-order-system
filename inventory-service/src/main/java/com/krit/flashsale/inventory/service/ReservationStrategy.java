package com.krit.flashsale.inventory.service;

public enum ReservationStrategy {
    NAIVE,       // read-compute-write, no protection (demonstrates overselling)
    OPTIMISTIC,  // @Version check + retry
    ATOMIC       // single conditional UPDATE
}