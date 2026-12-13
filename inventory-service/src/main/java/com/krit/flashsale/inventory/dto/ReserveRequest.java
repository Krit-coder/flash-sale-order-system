package com.krit.flashsale.inventory.dto;

import com.krit.flashsale.inventory.service.ReservationStrategy;
import jakarta.validation.constraints.*;

public record ReserveRequest(
        @NotNull @Positive Long orderId,
        @NotBlank String productCode,
        @NotNull @Min(1) @Max(2) Integer quantity,
        ReservationStrategy strategy          // optional: null = configured default
) {}