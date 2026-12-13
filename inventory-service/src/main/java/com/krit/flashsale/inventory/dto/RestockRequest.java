package com.krit.flashsale.inventory.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record RestockRequest(
        @NotNull(message = "quantity is required")
        @Positive(message = "quantity must be positive")
        @Max(value = 100_000, message = "quantity must be at most 100000 per restock")
        Integer quantity
) {}