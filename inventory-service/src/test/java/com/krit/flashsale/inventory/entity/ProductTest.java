package com.krit.flashsale.inventory.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductTest {

    private Product product() {
        return Product.create("IPHONE-17", "iPhone 17", new BigDecimal("79999.00"), 10);
    }

    @Test
    @DisplayName("reserve moves units from available to reserved")
    void reserveMovesUnits() {
        Product product = product();

        product.reserve(3);

        assertThat(product.getAvailableQty()).isEqualTo(7);
        assertThat(product.getReservedQty()).isEqualTo(3);
    }

    @Test
    @DisplayName("cannot reserve more than is available, and stock stays unchanged")
    void cannotOverReserve() {
        Product product = product();

        assertThatThrownBy(() -> product.reserve(11)).isInstanceOf(IllegalStateException.class);
        assertThat(product.getAvailableQty()).isEqualTo(10);
        assertThat(product.getReservedQty()).isZero();
    }

    @Test
    @DisplayName("reserve quantity must be positive")
    void reserveZeroIsInvalid() {
        assertThatThrownBy(() -> product().reserve(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("restock must be positive")
    void negativeRestockIsInvalid() {
        assertThatThrownBy(() -> product().addStock(-5)).isInstanceOf(IllegalArgumentException.class);
    }
}