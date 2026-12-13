package com.krit.flashsale.inventory.dto;

import com.krit.flashsale.inventory.entity.Product;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(
        String productCode,
        String name,
        BigDecimal price,
        Integer availableQty,
        Integer reservedQty,
        LocalDateTime updatedAt
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getProductCode(),
                product.getName(),
                product.getPrice(),
                product.getAvailableQty(),
                product.getReservedQty(),
                product.getUpdatedAt()
        );
    }
}