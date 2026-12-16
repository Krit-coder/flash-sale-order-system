package com.krit.flashsale.inventory.service;

import com.krit.flashsale.inventory.TestcontainersConfiguration;
import com.krit.flashsale.inventory.dto.ReservationResult;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.repository.ProductRepository;
import com.krit.flashsale.inventory.repository.StockReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "inventory.reservation.strategy=ATOMIC")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ReservationConcurrencyIntegrationTest {

    private static final String SKU = "IT-ATOMIC";
    private static final int STOCK = 10;
    private static final int BUYERS = 50;

    @Autowired ReservationService reservationService;
    @Autowired ProductRepository productRepository;
    @Autowired StockReservationRepository reservationRepository;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void freshProduct() {
        // children first (FK), then the product: every test starts from the same state
        jdbc.update("DELETE FROM stock_reservations WHERE product_code = ?", SKU);
        jdbc.update("DELETE FROM products WHERE product_code = ?", SKU);
        productRepository.save(Product.create(SKU, "Integration test product", new BigDecimal("999.00"), STOCK));
    }

    @Test
    @DisplayName("50 buyers race for 10 units: exactly 10 sold, 40 SOLD_OUT, zero oversold")
    void concurrentBuyersNeverOversell() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(BUYERS);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<ReservationResult>> results = new ArrayList<>();

        for (int i = 0; i < BUYERS; i++) {
            long orderId = 900_000L + i;                       // unique order per buyer
            results.add(pool.submit(() -> {
                startGate.await();                             // every thread waits here...
                return reservationService.reserve(orderId, SKU, 1);
            }));
        }
        startGate.countDown();                                 // ...then all are released at once

        int sold = 0, soldOut = 0;
        for (Future<ReservationResult> future : results) {
            ReservationResult result = future.get(30, TimeUnit.SECONDS);
            if (result.success()) sold++;
            else if (ReservationResult.SOLD_OUT.equals(result.failureReason())) soldOut++;
        }
        pool.shutdown();

        assertThat(sold).isEqualTo(STOCK);
        assertThat(soldOut).isEqualTo(BUYERS - STOCK);

        Product product = productRepository.findById(SKU).orElseThrow();
        assertThat(product.getAvailableQty()).isZero();
        assertThat(product.getReservedQty()).isEqualTo(STOCK);
        assertThat(reservationRepository.countByProductCode(SKU)).isEqualTo(STOCK);
    }
}