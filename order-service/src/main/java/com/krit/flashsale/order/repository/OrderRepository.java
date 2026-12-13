package com.krit.flashsale.order.repository;

import com.krit.flashsale.order.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    // SELECT * FROM orders WHERE idempotency_key = ?
    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    // SELECT * FROM orders WHERE user_id = ? ORDER BY created_at DESC
    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);
}