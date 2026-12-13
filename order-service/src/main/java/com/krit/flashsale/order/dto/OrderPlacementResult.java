package com.krit.flashsale.order.dto;

// replayed = true when the Idempotency-Key was already used (same order returned)
public record OrderPlacementResult(OrderResponse order, boolean replayed) {}