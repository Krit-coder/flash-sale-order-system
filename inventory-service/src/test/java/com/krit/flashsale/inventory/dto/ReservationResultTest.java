package com.krit.flashsale.inventory.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationResultTest {

    @Test
    @DisplayName("success: total = unit price x quantity, exactly (no floating point error)")
    void successComputesExactTotal() {
        ReservationResult result = ReservationResult.success(1L, "IPHONE-17", 2, new BigDecimal("79999.00"), 1);

        assertThat(result.success()).isTrue();
        assertThat(result.totalAmount()).isEqualByComparingTo("159998.00");
    }

    @Test
    @DisplayName("failure: carries the reason and no price")
    void failureHasReasonAndNoPrice() {
        ReservationResult result = ReservationResult.failure(1L, "IPHONE-17", 1, ReservationResult.SOLD_OUT, 1);

        assertThat(result.success()).isFalse();
        assertThat(result.failureReason()).isEqualTo("SOLD_OUT");
        assertThat(result.unitPrice()).isNull();
        assertThat(result.totalAmount()).isNull();
    }
}