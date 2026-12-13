package com.krit.flashsale.inventory.controller;

import com.krit.flashsale.inventory.dto.ReservationResult;
import com.krit.flashsale.inventory.dto.ReserveRequest;
import com.krit.flashsale.inventory.dto.StressTestRequest;
import com.krit.flashsale.inventory.dto.StressTestResult;
import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.service.ReservationService;
import com.krit.flashsale.inventory.service.StressTestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/dev")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "inventory.dev-tools", name = "enabled", havingValue = "true")
public class DevToolsController {

    private final ReservationService reservationService;
    private final StressTestService stressTestService;

    @PostMapping("/reservations")
    public ReservationResult reserve(@Valid @RequestBody ReserveRequest request) {
        return request.strategy() == null
                ? reservationService.reserve(request.orderId(), request.productCode(), request.quantity())
                : reservationService.reserve(request.orderId(), request.productCode(), request.quantity(),
                request.strategy());
    }

    @PostMapping("/reservations/{orderId}/commit")
    public Map<String, Object> commit(@PathVariable Long orderId) {
        ReservationStatus status = reservationService.commit(orderId);
        return Map.of("orderId", orderId, "status", status);
    }

    @PostMapping("/reservations/{orderId}/release")
    public Map<String, Object> release(@PathVariable Long orderId) {
        ReservationStatus status = reservationService.release(orderId);
        return Map.of("orderId", orderId, "status", status);
    }

    @PostMapping("/stress-test")
    public StressTestResult stressTest(@Valid @RequestBody StressTestRequest request) {
        return stressTestService.run(request);
    }
}