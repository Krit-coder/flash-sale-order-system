package com.krit.flashsale.order.controller;

import com.krit.flashsale.order.dto.CreateOrderRequest;
import com.krit.flashsale.order.dto.OrderPlacementResult;
import com.krit.flashsale.order.dto.OrderResponse;
import com.krit.flashsale.order.service.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<OrderResponse> placeOrder(
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency-Key header must not be blank")
            @Size(max = 64, message = "Idempotency-Key must be at most 64 characters") String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {

        OrderPlacementResult result = orderService.placeOrder(request, idempotencyKey);
        OrderResponse order = result.order();

        return ResponseEntity
                .accepted()                                            // 202
                .location(URI.create("/api/orders/" + order.id()))    // where to poll
                .header("Idempotent-Replayed", String.valueOf(result.replayed()))
                .body(order);
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(@PathVariable Long id) {
        return orderService.getOrder(id);
    }

    @GetMapping
    public List<OrderResponse> getOrdersByUser(@RequestParam Long userId) {
        return orderService.getOrdersByUser(userId);
    }
}