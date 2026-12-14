package com.krit.flashsale.payment.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_ref", nullable = false, unique = true, length = 30)
    private String paymentRef;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "failure_reason", length = 100)
    private String failureReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static Payment succeeded(Long orderId, BigDecimal amount, String paymentRef) {
        return create(orderId, amount, paymentRef, PaymentStatus.SUCCEEDED, null);
    }

    public static Payment failed(Long orderId, BigDecimal amount, String paymentRef, String reason) {
        return create(orderId, amount, paymentRef, PaymentStatus.FAILED, reason);
    }

    private static Payment create(Long orderId, BigDecimal amount, String paymentRef,
                                  PaymentStatus status, String reason) {
        Payment p = new Payment();
        p.orderId = orderId;
        p.amount = amount;
        p.paymentRef = paymentRef;
        p.status = status;
        p.failureReason = reason;
        return p;
    }
}