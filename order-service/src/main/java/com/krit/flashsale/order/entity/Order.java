package com.krit.flashsale.order.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)   // JPA needs it; others shouldn't use it
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, unique = true, length = 30)
    private String orderNumber;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "product_code", nullable = false, length = 30)
    private String productCode;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "unit_price", precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "total_amount", precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(name = "failure_reason", length = 100)
    private String failureReason;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 64)
    private String idempotencyKey;

    @Version
    private Integer version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    // Factory method: the ONLY way to create a new order, always starts as PENDING
    public static Order create(String orderNumber, Long userId, String productCode,
                               Integer quantity, String idempotencyKey) {
        Order order = new Order();
        order.orderNumber = orderNumber;
        order.userId = userId;
        order.productCode = productCode;
        order.quantity = quantity;
        order.idempotencyKey = idempotencyKey;
        order.status = OrderStatus.PENDING;
        return order;
    }

    // StockReserved: inventory held the stock and told us the price
    public void markStockReserved(BigDecimal unitPrice, BigDecimal totalAmount) {
        requireStatus(OrderStatus.PENDING);
        this.unitPrice = unitPrice;
        this.totalAmount = totalAmount;
        this.status = OrderStatus.AWAITING_PAYMENT;
    }

    // StockReservationFailed: sold out or unknown product
    public void reject(String reason) {
        requireStatus(OrderStatus.PENDING);
        this.failureReason = reason;
        this.status = OrderStatus.REJECTED;
    }

    // PaymentCompleted
    public void confirm() {
        requireStatus(OrderStatus.AWAITING_PAYMENT);
        this.status = OrderStatus.CONFIRMED;
    }

    // PaymentFailed: the order is cancelled; inventory releases the stock in parallel
    public void cancel(String reason) {
        requireStatus(OrderStatus.AWAITING_PAYMENT);
        this.failureReason = reason;
        this.status = OrderStatus.CANCELLED;
    }

    private void requireStatus(OrderStatus expected) {
        if (this.status != expected) {
            throw new IllegalStateException(
                    "Order " + id + " is " + status + ", expected " + expected);
        }
    }

    // Used for idempotency: does a replayed request carry the same data?
    public boolean matches(Long userId, String productCode, Integer quantity) {
        return this.userId.equals(userId)
                && this.productCode.equals(productCode)
                && this.quantity.equals(quantity);
    }
}