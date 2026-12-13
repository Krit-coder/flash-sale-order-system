package com.krit.flashsale.inventory.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record CreateProductRequest(

        @NotBlank(message = "productCode is required")
        @Size(max = 30, message = "productCode must be at most 30 characters")
        @Pattern(regexp = "^[A-Z0-9-]+$", message = "productCode may contain only A-Z, 0-9 and '-'")
        String productCode,

        @NotBlank(message = "name is required")
        @Size(max = 100, message = "name must be at most 100 characters")
        String name,

        @NotNull(message = "price is required")
        @DecimalMin(value = "0.01", message = "price must be greater than 0")
        @Digits(integer = 8, fraction = 2, message = "price can have at most 8 digits and 2 decimals")
        BigDecimal price,

        @NotNull(message = "initialStock is required")
        @PositiveOrZero(message = "initialStock cannot be negative")
        Integer initialStock
) {}