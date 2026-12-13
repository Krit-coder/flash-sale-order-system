package com.krit.flashsale.inventory.dto;

import java.math.BigDecimal;

public record ReservationResult(
        boolean success,
        Long orderId,
        String productCode,
        int quantity,
        BigDecimal unitPrice,        // filled on success; the order needs it for payment
        BigDecimal totalAmount,
        String failureReason,        // SOLD_OUT, PRODUCT_NOT_FOUND, CONCURRENCY_CONFLICT
        int attempts                 // >1 only for OPTIMISTIC retries
) {
    public static final String SOLD_OUT = "SOLD_OUT";
    public static final String PRODUCT_NOT_FOUND = "PRODUCT_NOT_FOUND";
    public static final String CONCURRENCY_CONFLICT = "CONCURRENCY_CONFLICT";

    public static ReservationResult success(Long orderId, String productCode, int quantity,
                                            BigDecimal unitPrice, int attempts) {
        return new ReservationResult(true, orderId, productCode, quantity, unitPrice,
                unitPrice.multiply(BigDecimal.valueOf(quantity)), null, attempts);
    }

    public static ReservationResult failure(Long orderId, String productCode, int quantity,
                                            String reason, int attempts) {
        return new ReservationResult(false, orderId, productCode, quantity, null, null, reason, attempts);
    }
}