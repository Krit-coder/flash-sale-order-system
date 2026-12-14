package com.krit.flashsale.payment.event;

import com.krit.flashsale.payment.entity.Payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentCompletedEvent(
        String eventId,
        Long orderId,
        String paymentRef,
        BigDecimal amount,
        Instant occurredAt
) {
    public static final String TYPE = "PaymentCompleted";

    public static PaymentCompletedEvent from(Payment payment) {
        return new PaymentCompletedEvent(UUID.randomUUID().toString(), payment.getOrderId(),
                payment.getPaymentRef(), payment.getAmount(), Instant.now());
    }
}