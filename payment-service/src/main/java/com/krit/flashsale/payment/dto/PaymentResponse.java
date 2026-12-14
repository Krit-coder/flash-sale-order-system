package com.krit.flashsale.payment.dto;

import com.krit.flashsale.payment.entity.Payment;
import com.krit.flashsale.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(String paymentRef, Long orderId, BigDecimal amount,
                              PaymentStatus status, String failureReason, LocalDateTime createdAt) {

    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getPaymentRef(), p.getOrderId(), p.getAmount(),
                p.getStatus(), p.getFailureReason(), p.getCreatedAt());
    }
}