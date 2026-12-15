package com.krit.flashsale.order.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {
    private static final BigDecimal PRICE = new BigDecimal("79999.00");

    private Order newOrder() {
        return Order.create("FS-20261215-ABCDEF12", 1L, "IPHONE-17", 1, "key-1");
    }

    @Test
    @DisplayName("a new order starts PENDING with no price")
    void newOrderIsPending() {
        Order order = newOrder();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getUnitPrice()).isNull();
        assertThat(order.getTotalAmount()).isNull();
    }

    @Test
    @DisplayName("StockReserved: PENDING -> AWAITING_PAYMENT and the price is recorded")
    void stockReservedRecordsPrice() {
        Order order = newOrder();

        order.markStockReserved(PRICE, PRICE);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.AWAITING_PAYMENT);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("79999.00");
    }

    @Test
    @DisplayName("reservation failed: PENDING -> REJECTED with the reason")
    void rejectStoresReason() {
        Order order = newOrder();

        order.reject("SOLD_OUT");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(order.getFailureReason()).isEqualTo("SOLD_OUT");
    }

    @Test
    @DisplayName("payment completed: AWAITING_PAYMENT -> CONFIRMED")
    void confirmAfterReservation() {
        Order order = newOrder();
        order.markStockReserved(PRICE, PRICE);

        order.confirm();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    @DisplayName("payment failed: AWAITING_PAYMENT -> CANCELLED with the reason")
    void cancelAfterReservation() {
        Order order = newOrder();
        order.markStockReserved(PRICE, PRICE);

        order.cancel("CARD_DECLINED");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getFailureReason()).isEqualTo("CARD_DECLINED");
    }

    @Test
    @DisplayName("cannot confirm an order whose stock isn't reserved yet")
    void confirmWhilePendingIsRejected() {
        Order order = newOrder();

        assertThatThrownBy(order::confirm)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("expected AWAITING_PAYMENT");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);   // unchanged
    }

    @Test
    @DisplayName("a final state (REJECTED) can never change again")
    void rejectedOrderCannotBeReserved() {
        Order order = newOrder();
        order.reject("SOLD_OUT");

        assertThatThrownBy(() -> order.markStockReserved(PRICE, PRICE))
                .isInstanceOf(IllegalStateException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
    }

    @Test
    @DisplayName("matches() compares the business fields used for idempotency")
    void matchesComparesBusinessFields() {
        Order order = newOrder();

        assertThat(order.matches(1L, "IPHONE-17", 1)).isTrue();
        assertThat(order.matches(1L, "IPHONE-17", 2)).isFalse();
        assertThat(order.matches(2L, "IPHONE-17", 1)).isFalse();
    }
}