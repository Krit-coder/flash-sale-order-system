package com.krit.flashsale.order.service;

import com.krit.flashsale.order.dto.CreateOrderRequest;
import com.krit.flashsale.order.dto.OrderPlacementResult;
import com.krit.flashsale.order.dto.OrderResponse;
import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.entity.OrderStatus;
import com.krit.flashsale.order.exception.IdempotencyKeyConflictException;
import com.krit.flashsale.order.exception.OrderNotFoundException;
import com.krit.flashsale.order.live.OrderChanged;
import com.krit.flashsale.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;

import com.krit.flashsale.order.config.KafkaTopics;
import com.krit.flashsale.order.event.OrderCreatedEvent;
import com.krit.flashsale.order.outbox.OutboxService;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    private final OrderRepository orderRepository;
    private final TransactionTemplate transactionTemplate;
    private final OutboxService outboxService;
    private final ApplicationEventPublisher eventPublisher;

    public OrderPlacementResult placeOrder(CreateOrderRequest request, String idempotencyKey) {

        // 1. Seen this key before? Return the same order (double click / client retry)
        Optional<Order> existing = orderRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), request, idempotencyKey);
        }

        // 2. New key: create a PENDING order
        Order order = Order.create(
                generateOrderNumber(),
                request.userId(),
                request.productCode(),
                request.quantity(),
                idempotencyKey
        );

        try {
            // ONE transaction: the order row AND its outbox event, so both or neither
            Order saved = transactionTemplate.execute(tx -> {
                Order persisted = orderRepository.saveAndFlush(order);
                OrderCreatedEvent event = OrderCreatedEvent.from(persisted);
                outboxService.enqueue(KafkaTopics.ORDER_EVENTS, persisted.getId(),
                        OrderCreatedEvent.TYPE, event.eventId(), event);
                eventPublisher.publishEvent(new OrderChanged(OrderResponse.from(persisted)));
                return persisted;
            });

            log.info("Order {} created for user {} (product={}, qty={})",
                    saved.getOrderNumber(), saved.getUserId(),
                    saved.getProductCode(), saved.getQuantity());
            return new OrderPlacementResult(OrderResponse.from(saved), false);

        } catch (DataIntegrityViolationException e) {
            // (unchanged) same Idempotency-Key raced: return the winner's order
            log.info("Concurrent request with Idempotency-Key {} detected, returning existing order",
                    idempotencyKey);
            Order winner = orderRepository.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> e);
            return replay(winner, request, idempotencyKey);
        }
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id) {
        return orderRepository.findById(id)
                .map(OrderResponse::from)
                .orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrdersByUser(Long userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    private OrderPlacementResult replay(Order existing, CreateOrderRequest request, String key) {
        if (!existing.matches(request.userId(), request.productCode(), request.quantity())) {
            throw new IdempotencyKeyConflictException(key);
        }
        return new OrderPlacementResult(OrderResponse.from(existing), true);
    }

    // e.g. FS-20261213-7F3A9C2E
    private String generateOrderNumber() {
        String suffix = UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 8)
                .toUpperCase();
        return "FS-" + LocalDate.now().format(ORDER_DATE) + "-" + suffix;
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getRecentOrders() {
        return orderRepository.findTop50ByOrderByIdDesc().stream().map(OrderResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Map<OrderStatus, Long> getStatusCounts(String productCode) {
        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status, 0L);
        }
        List<OrderRepository.StatusCount> rows = (productCode == null)
                ? orderRepository.countByStatus()
                : orderRepository.countByStatusForProduct(productCode);
        rows.forEach(c -> counts.put(c.getStatus(), c.getTotal()));
        return counts;
    }
}