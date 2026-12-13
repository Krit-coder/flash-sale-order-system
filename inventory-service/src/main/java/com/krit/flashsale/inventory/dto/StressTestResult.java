package com.krit.flashsale.inventory.dto;

import com.krit.flashsale.inventory.service.ReservationStrategy;

public record StressTestResult(
        ReservationStrategy strategy,
        int initialStock,
        int buyers,
        int threads,
        int succeeded,             // buyers who got a reservation
        int rejectedSoldOut,       // correctly told "sold out"
        int rejectedConflict,      // gave up after optimistic retries
        int errors,                // unexpected exceptions
        long totalAttempts,        // includes retries
        long reservationsCreated,  // rows in stock_reservations
        int stockDeducted,         // initialStock - final available
        int finalAvailable,
        int finalReserved,
        long oversoldUnits,        // reservations beyond real stock: must be 0!
        long durationMs
) {}