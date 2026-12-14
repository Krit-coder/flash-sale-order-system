package com.krit.flashsale.payment.event;

import com.krit.flashsale.payment.entity.Payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentFailedEvent(
        String eventId,
        Long orderId,
        String paymentRef,
        BigDecimal amount,
        String reason,
        Instant occurredAt
) {
    public static final String TYPE = "PaymentFailed";

    public static PaymentFailedEvent from(Payment payment) {
        return new PaymentFailedEvent(UUID.randomUUID().toString(), payment.getOrderId(),
                payment.getPaymentRef(), payment.getAmount(), payment.getFailureReason(), Instant.now());
    }
}