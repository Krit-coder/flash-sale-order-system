package com.krit.flashsale.order.controller;

import com.krit.flashsale.order.dto.OrderResponse;
import com.krit.flashsale.order.entity.OrderStatus;
import com.krit.flashsale.order.live.OrderLiveStream;
import com.krit.flashsale.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderDashboardController {

    private final OrderLiveStream liveStream;
    private final OrderService orderService;

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return liveStream.subscribe();
    }

    @GetMapping("/recent")
    public List<OrderResponse> recent() {
        return orderService.getRecentOrders();
    }

    @GetMapping("/stats")
    public Map<OrderStatus, Long> stats(@RequestParam(required = false) String productCode) {
        return orderService.getStatusCounts(productCode);
    }
}