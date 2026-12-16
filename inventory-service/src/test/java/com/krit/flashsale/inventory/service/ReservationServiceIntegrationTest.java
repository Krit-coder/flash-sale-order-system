package com.krit.flashsale.inventory.service;

import com.krit.flashsale.inventory.TestcontainersConfiguration;
import com.krit.flashsale.inventory.dto.ReservationResult;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.entity.StockReservation;
import com.krit.flashsale.inventory.exception.ReservationNotFoundException;
import com.krit.flashsale.inventory.repository.ProductRepository;
import com.krit.flashsale.inventory.repository.StockReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "inventory.reservation.strategy=ATOMIC")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ReservationServiceIntegrationTest {

    private static final String SKU = "IT-SVC";
    private static final int STOCK = 5;

    @Autowired ReservationService reservationService;
    @Autowired ProductRepository productRepository;
    @Autowired StockReservationRepository reservationRepository;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void freshProduct() {
        jdbc.update("DELETE FROM stock_reservations WHERE product_code = ?", SKU);
        jdbc.update("DELETE FROM products WHERE product_code = ?", SKU);
        productRepository.save(Product.create(SKU, "Service test product", new BigDecimal("999.00"), STOCK));
    }

    // ---------- every strategy, single buyer ----------

    @ParameterizedTest(name = "{0}: reserve moves units from available to reserved")
    @EnumSource(ReservationStrategy.class)
    void reserveSucceeds(ReservationStrategy strategy) {
        ReservationResult result = reservationService.reserve(700_001L, SKU, 2, strategy);

        assertThat(result.success()).isTrue();
        assertThat(result.totalAmount()).isEqualByComparingTo("1998.00");
        assertStock(3, 2);
        assertThat(statusOf(700_001L)).isEqualTo(ReservationStatus.RESERVED);
    }

    @ParameterizedTest(name = "{0}: more than available -> SOLD_OUT, nothing changes")
    @EnumSource(ReservationStrategy.class)
    void soldOut(ReservationStrategy strategy) {
        ReservationResult result = reservationService.reserve(700_002L, SKU, STOCK + 1, strategy);

        assertThat(result.success()).isFalse();
        assertThat(result.failureReason()).isEqualTo(ReservationResult.SOLD_OUT);
        assertStock(STOCK, 0);
        assertThat(reservationRepository.findByOrderId(700_002L)).isEmpty();
    }

    @ParameterizedTest(name = "{0}: unknown product -> PRODUCT_NOT_FOUND")
    @EnumSource(ReservationStrategy.class)
    void unknownProduct(ReservationStrategy strategy) {
        ReservationResult result = reservationService.reserve(700_003L, "NO-SUCH-SKU", 1, strategy);

        assertThat(result.success()).isFalse();
        assertThat(result.failureReason()).isEqualTo(ReservationResult.PRODUCT_NOT_FOUND);
    }

    // ---------- idempotency + state rules ----------

    @Test
    @DisplayName("same order reserved twice: stock taken once")
    void sameOrderTwiceIsIdempotent() {
        reservationService.reserve(700_004L, SKU, 2);
        ReservationResult second = reservationService.reserve(700_004L, SKU, 2);

        assertThat(second.success()).isTrue();
        assertStock(3, 2);                      // NOT 1 available / 4 reserved
    }

    @Test
    @DisplayName("commit twice: second call is a no-op")
    void commitTwiceIsSafe() {
        reservationService.reserve(700_005L, SKU, 2);

        assertThat(reservationService.commit(700_005L)).isEqualTo(ReservationStatus.COMMITTED);
        assertThat(reservationService.commit(700_005L)).isEqualTo(ReservationStatus.COMMITTED);
        assertStock(3, 0);                      // sold: not returned, no longer reserved
    }

    @Test
    @DisplayName("release twice: second call is a no-op")
    void releaseTwiceIsSafe() {
        reservationService.reserve(700_006L, SKU, 2);

        assertThat(reservationService.release(700_006L)).isEqualTo(ReservationStatus.RELEASED);
        assertThat(reservationService.release(700_006L)).isEqualTo(ReservationStatus.RELEASED);
        assertStock(STOCK, 0);                  // returned exactly once
    }

    @Test
    @DisplayName("release after commit is rejected: paid units never come back")
    void releaseAfterCommitIsRejected() {
        reservationService.reserve(700_007L, SKU, 2);
        reservationService.commit(700_007L);

        assertThatThrownBy(() -> reservationService.release(700_007L))
                .isInstanceOf(IllegalStateException.class);
        assertStock(3, 0);
    }

    @Test
    @DisplayName("commit after release is rejected")
    void commitAfterReleaseIsRejected() {
        reservationService.reserve(700_008L, SKU, 2);
        reservationService.release(700_008L);

        assertThatThrownBy(() -> reservationService.commit(700_008L))
                .isInstanceOf(IllegalStateException.class);
        assertStock(STOCK, 0);
    }

    @Test
    @DisplayName("commit for an order with no reservation: ReservationNotFoundException")
    void unknownOrder() {
        assertThatThrownBy(() -> reservationService.commit(999_999L))
                .isInstanceOf(ReservationNotFoundException.class);
    }

    // ---------- OPTIMISTIC under concurrency ----------

    @Test
    @DisplayName("OPTIMISTIC: 30 buyers race for 5 units, never oversold")
    void optimisticNeverOversells() throws Exception {
        int buyers = 30;
        ExecutorService pool = Executors.newFixedThreadPool(buyers);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<ReservationResult>> results = new ArrayList<>();

        for (int i = 0; i < buyers; i++) {
            long orderId = 710_000L + i;
            results.add(pool.submit(() -> {
                startGate.await();
                return reservationService.reserve(orderId, SKU, 1, ReservationStrategy.OPTIMISTIC);
            }));
        }
        startGate.countDown();

        int sold = 0;
        for (Future<ReservationResult> future : results) {
            if (future.get(30, TimeUnit.SECONDS).success()) sold++;
        }
        pool.shutdown();

        // some buyers may give up after 5 version conflicts; what matters is: never more than STOCK
        assertThat(sold).isBetween(1, STOCK);
        assertStock(STOCK - sold, sold);
        assertThat(reservationRepository.countByProductCode(SKU)).isEqualTo(sold);
    }

    // --- helpers ---

    private void assertStock(int available, int reserved) {
        Product product = productRepository.findById(SKU).orElseThrow();
        assertThat(product.getAvailableQty()).as("available").isEqualTo(available);
        assertThat(product.getReservedQty()).as("reserved").isEqualTo(reserved);
    }

    private ReservationStatus statusOf(long orderId) {
        return reservationRepository.findByOrderId(orderId).map(StockReservation::getStatus).orElse(null);
    }
}