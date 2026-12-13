package com.krit.flashsale.inventory.dto;

import com.krit.flashsale.inventory.service.ReservationStrategy;
import jakarta.validation.constraints.*;

public record StressTestRequest(
        @NotBlank String productCode,
        @NotNull @Min(1) @Max(10_000) Integer initialStock,
        @NotNull @Min(1) @Max(20_000) Integer buyers,
        @NotNull @Min(1) @Max(200) Integer threads,
        @NotNull ReservationStrategy strategy
) {}