package com.krit.flashsale.inventory.service;

import com.krit.flashsale.inventory.dto.ReservationResult;
import com.krit.flashsale.inventory.dto.StressTestRequest;
import com.krit.flashsale.inventory.dto.StressTestResult;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.exception.ProductNotFoundException;
import com.krit.flashsale.inventory.repository.ProductRepository;
import com.krit.flashsale.inventory.repository.StockReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "inventory.dev-tools", name = "enabled", havingValue = "true")
public class StressTestService {

    private static final long BASE_ORDER_ID = 9_000_000_000L;   // far away from real order ids

    private final ReservationService reservationService;
    private final ProductRepository productRepository;
    private final StockReservationRepository reservationRepository;
    private final TransactionTemplate transactionTemplate;

    public StressTestResult run(StressTestRequest request) {
        String code = request.productCode();
        if (!productRepository.existsById(code)) {
            throw new ProductNotFoundException(code);
        }

        // 1. Clean slate: remove old reservations, set stock
        transactionTemplate.executeWithoutResult(tx -> {
            reservationRepository.deleteByProductCode(code);
            productRepository.resetStock(code, request.initialStock());
        });

        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        AtomicLong attempts = new AtomicLong();

        // 2. All buyers wait at the "start gun" so they hit the database together
        CountDownLatch startGun = new CountDownLatch(1);
        long startNanos;

        try (ExecutorService pool = Executors.newFixedThreadPool(request.threads())) {
            for (int i = 0; i < request.buyers(); i++) {
                long orderId = BASE_ORDER_ID + i;
                pool.submit(() -> {
                    try {
                        startGun.await();
                        ReservationResult r = reservationService.reserve(orderId, code, 1, request.strategy());
                        attempts.addAndGet(r.attempts());
                        if (r.success()) {
                            succeeded.incrementAndGet();
                        } else if (ReservationResult.CONCURRENCY_CONFLICT.equals(r.failureReason())) {
                            conflict.incrementAndGet();
                        } else {
                            soldOut.incrementAndGet();
                        }
                    } catch (Exception e) {
                        errors.incrementAndGet();
                        log.warn("Buyer {} failed: {}", orderId, e.getMessage());
                    }
                });
            }
            startNanos = System.nanoTime();
            startGun.countDown();          // GO!
        }                                  // try-with-resources waits for all tasks (Java 21)
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000;

        // 3. Measure the truth from the database
        Product product = productRepository.findById(code).orElseThrow();
        long reservations = reservationRepository.countByProductCode(code);
        int stockDeducted = request.initialStock() - product.getAvailableQty();
        long oversold = Math.max(0, reservations - request.initialStock());

        StressTestResult result = new StressTestResult(
                request.strategy(), request.initialStock(), request.buyers(), request.threads(),
                succeeded.get(), soldOut.get(), conflict.get(), errors.get(), attempts.get(),
                reservations, stockDeducted, product.getAvailableQty(), product.getReservedQty(),
                oversold, durationMs);

        log.info("Stress test finished: {}", result);
        return result;
    }
}