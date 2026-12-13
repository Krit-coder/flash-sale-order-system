package com.krit.flashsale.inventory.repository;

import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.entity.StockReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StockReservationRepository extends JpaRepository<StockReservation, Long> {

    Optional<StockReservation> findByOrderId(Long orderId);

    long countByProductCode(String productCode);

    // Change status ONLY if it is currently 'from', so duplicate events change nothing
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE StockReservation r
               SET r.status    = :to,
                   r.updatedAt = LOCAL DATETIME
             WHERE r.orderId = :orderId
               AND r.status  = :from
            """)
    int transition(@Param("orderId") Long orderId,
                   @Param("from") ReservationStatus from,
                   @Param("to") ReservationStatus to);

    // Dev tool: clean up before a stress test
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM StockReservation r WHERE r.productCode = :code")
    int deleteByProductCode(@Param("code") String productCode);
}