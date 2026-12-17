package com.krit.flashsale.order.repository;

import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.entity.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    // SELECT * FROM orders WHERE idempotency_key = ?
    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    // SELECT * FROM orders WHERE user_id = ? ORDER BY created_at DESC
    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);

    // newest first, for the dashboard's initial load
    List<Order> findTop50ByOrderByIdDesc();

    // SELECT status, COUNT(*) FROM orders GROUP BY status
    @Query("SELECT o.status AS status, COUNT(o) AS total FROM Order o GROUP BY o.status")
    List<StatusCount> countByStatus();

    @Query("""
            SELECT o.status AS status, COUNT(o) AS total
            FROM Order o
            WHERE o.productCode = :productCode
            GROUP BY o.status
            """)
    List<StatusCount> countByStatusForProduct(@Param("productCode") String productCode);

    interface StatusCount {
        OrderStatus getStatus();
        long getTotal();
    }
}