package com.krit.flashsale.inventory.repository;

import com.krit.flashsale.inventory.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, String> {

    // ATOMIC: check + write in ONE statement. Returns 1 if reserved, 0 if not enough stock.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Product p
               SET p.availableQty = p.availableQty - :qty,
                   p.reservedQty  = p.reservedQty + :qty,
                   p.version      = p.version + 1,
                   p.updatedAt    = LOCAL DATETIME
             WHERE p.productCode = :code
               AND p.availableQty >= :qty
            """)
    int reserveAtomically(@Param("code") String productCode, @Param("qty") int quantity);

    // Payment succeeded: reserved units are sold for good
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Product p
               SET p.reservedQty = p.reservedQty - :qty,
                   p.version     = p.version + 1,
                   p.updatedAt   = LOCAL DATETIME
             WHERE p.productCode = :code
               AND p.reservedQty >= :qty
            """)
    int commitReserved(@Param("code") String productCode, @Param("qty") int quantity);

    // Payment failed: put reserved units back on sale (compensation)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Product p
               SET p.availableQty = p.availableQty + :qty,
                   p.reservedQty  = p.reservedQty - :qty,
                   p.version      = p.version + 1,
                   p.updatedAt    = LOCAL DATETIME
             WHERE p.productCode = :code
               AND p.reservedQty >= :qty
            """)
    int releaseReserved(@Param("code") String productCode, @Param("qty") int quantity);

    // NAIVE (deliberately broken): blindly overwrites with values computed in Java
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Product p
               SET p.availableQty = :available,
                   p.reservedQty  = :reserved
             WHERE p.productCode = :code
            """)
    int overwriteStockNaive(@Param("code") String productCode,
                            @Param("available") int available,
                            @Param("reserved") int reserved);

    // Dev tool: reset stock before a stress test
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Product p
               SET p.availableQty = :stock,
                   p.reservedQty  = 0,
                   p.version      = p.version + 1,
                   p.updatedAt    = LOCAL DATETIME
             WHERE p.productCode = :code
            """)
    int resetStock(@Param("code") String productCode, @Param("stock") int stock);

    // Cheap, lock-free read used only to reject early when clearly sold out
    @Query("SELECT p.availableQty FROM Product p WHERE p.productCode = :code")
    Optional<Integer> findAvailableQty(@Param("code") String productCode);
}