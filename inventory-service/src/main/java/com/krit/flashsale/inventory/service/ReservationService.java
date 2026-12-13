package com.krit.flashsale.inventory.service;

import com.krit.flashsale.inventory.dto.ReservationResult;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.entity.StockReservation;
import com.krit.flashsale.inventory.exception.ReservationNotFoundException;
import com.krit.flashsale.inventory.repository.ProductRepository;
import com.krit.flashsale.inventory.repository.StockReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

import static com.krit.flashsale.inventory.dto.ReservationResult.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationService {

    private static final int MAX_OPTIMISTIC_ATTEMPTS = 5;

    private final ProductRepository productRepository;
    private final StockReservationRepository reservationRepository;
    private final TransactionTemplate transactionTemplate;

    @Value("${inventory.reservation.strategy:ATOMIC}")
    private ReservationStrategy defaultStrategy;

    // ===================== RESERVE =====================

    public ReservationResult reserve(Long orderId, String productCode, int quantity) {
        return reserve(orderId, productCode, quantity, defaultStrategy);
    }

    public ReservationResult reserve(Long orderId, String productCode, int quantity,
                                     ReservationStrategy strategy) {
        // Idempotency: the same OrderCreated event delivered twice
        Optional<StockReservation> existing = reservationRepository.findByOrderId(orderId);
        if (existing.isPresent()) {
            log.info("Order {} already has a reservation, returning it", orderId);
            return resultFor(existing.get());
        }

        try {
            return switch (strategy) {
                case NAIVE -> transactionTemplate.execute(tx -> reserveNaive(orderId, productCode, quantity));
                case ATOMIC -> transactionTemplate.execute(tx -> reserveAtomic(orderId, productCode, quantity));
                case OPTIMISTIC -> reserveOptimisticWithRetry(orderId, productCode, quantity);
            };
        } catch (DataIntegrityViolationException e) {
            // Two copies of the same event raced: UNIQUE(order_id) let only one through.
            // The loser's whole transaction (including its stock change) was rolled back.
            return reservationRepository.findByOrderId(orderId)
                    .map(this::resultFor)
                    .orElseThrow(() -> e);
        }
    }

    // ---- ATOMIC: one conditional UPDATE ----
    private ReservationResult reserveAtomic(Long orderId, String productCode, int quantity) {
        // 1. Fast path: lock-free read. If clearly sold out, don't touch the row lock at all.
        Optional<Integer> available = productRepository.findAvailableQty(productCode);
        if (available.isEmpty()) {
            return failure(orderId, productCode, quantity, PRODUCT_NOT_FOUND, 1);
        }
        if (available.get() < quantity) {
            return failure(orderId, productCode, quantity, SOLD_OUT, 1);
        }

        // 2. Looks available: the conditional UPDATE is the real, authoritative check
        int updated = productRepository.reserveAtomically(productCode, quantity);
        if (updated == 0) {
            return failure(orderId, productCode, quantity, SOLD_OUT, 1);   // lost the race
        }
        Product product = productRepository.findById(productCode).orElseThrow();
        reservationRepository.save(StockReservation.create(orderId, productCode, quantity));
        return success(orderId, productCode, quantity, product.getPrice(), 1);
    }

    // ---- OPTIMISTIC: @Version check, retry on conflict ----
    private ReservationResult reserveOptimisticWithRetry(Long orderId, String productCode, int quantity) {
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_ATTEMPTS; attempt++) {
            final int currentAttempt = attempt;
            try {
                // each attempt = a NEW transaction
                return transactionTemplate.execute(
                        tx -> reserveOptimistic(orderId, productCode, quantity, currentAttempt));
            } catch (ConcurrencyFailureException  e) {
                log.debug("Order {}: version conflict on attempt {}", orderId, attempt);
            }
        }
        return failure(orderId, productCode, quantity, CONCURRENCY_CONFLICT, MAX_OPTIMISTIC_ATTEMPTS);
    }

    private ReservationResult reserveOptimistic(Long orderId, String productCode, int quantity, int attempt) {
        Optional<Product> found = productRepository.findById(productCode);
        if (found.isEmpty()) {
            return failure(orderId, productCode, quantity, PRODUCT_NOT_FOUND, attempt);
        }
        Product product = found.get();
        if (product.getAvailableQty() < quantity) {
            return failure(orderId, productCode, quantity, SOLD_OUT, attempt);
        }
        product.reserve(quantity);   // dirty checking -> UPDATE ... WHERE version = ?
        productRepository.flush();   // UPDATE now: take the row's exclusive lock BEFORE the
        // reservation INSERT (whose FK check would take a shared lock)
        reservationRepository.save(StockReservation.create(orderId, productCode, quantity));
        return success(orderId, productCode, quantity, product.getPrice(), attempt);
    }

    // ---- NAIVE: deliberately broken (lost updates) ----
    private ReservationResult reserveNaive(Long orderId, String productCode, int quantity) {
        Optional<Product> found = productRepository.findById(productCode);
        if (found.isEmpty()) {
            return failure(orderId, productCode, quantity, PRODUCT_NOT_FOUND, 1);
        }
        Product product = found.get();
        if (product.getAvailableQty() < quantity) {
            return failure(orderId, productCode, quantity, SOLD_OUT, 1);
        }
        // computed from a value other buyers may have changed already
        productRepository.overwriteStockNaive(productCode,
                product.getAvailableQty() - quantity,
                product.getReservedQty() + quantity);
        reservationRepository.save(StockReservation.create(orderId, productCode, quantity));
        return success(orderId, productCode, quantity, product.getPrice(), 1);
    }

    // ===================== COMMIT / RELEASE =====================

    @Transactional
    public ReservationStatus commit(Long orderId) {
        StockReservation reservation = reservationRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ReservationNotFoundException(orderId));

        if (reservation.getStatus() == ReservationStatus.COMMITTED) {
            return ReservationStatus.COMMITTED;                       // duplicate event
        }
        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            throw new IllegalStateException("Reservation for order " + orderId + " was already released");
        }

        int changed = reservationRepository.transition(orderId,
                ReservationStatus.RESERVED, ReservationStatus.COMMITTED);
        if (changed == 0) {
            return currentStatus(orderId);                           // someone else got there first
        }
        if (productRepository.commitReserved(reservation.getProductCode(), reservation.getQuantity()) == 0) {
            throw new IllegalStateException("Reserved stock missing for order " + orderId); // rolls back
        }
        log.info("Order {}: reservation COMMITTED", orderId);
        return ReservationStatus.COMMITTED;
    }

    @Transactional
    public ReservationStatus release(Long orderId) {
        StockReservation reservation = reservationRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ReservationNotFoundException(orderId));

        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            return ReservationStatus.RELEASED;                        // duplicate event
        }
        if (reservation.getStatus() == ReservationStatus.COMMITTED) {
            throw new IllegalStateException("Reservation for order " + orderId + " was already committed");
        }

        int changed = reservationRepository.transition(orderId,
                ReservationStatus.RESERVED, ReservationStatus.RELEASED);
        if (changed == 0) {
            return currentStatus(orderId);
        }
        if (productRepository.releaseReserved(reservation.getProductCode(), reservation.getQuantity()) == 0) {
            throw new IllegalStateException("Reserved stock missing for order " + orderId);
        }
        log.info("Order {}: reservation RELEASED, {} unit(s) back on sale", orderId, reservation.getQuantity());
        return ReservationStatus.RELEASED;
    }

    // ===================== helpers =====================

    private ReservationStatus currentStatus(Long orderId) {
        return reservationRepository.findByOrderId(orderId)
                .map(StockReservation::getStatus)
                .orElseThrow(() -> new ReservationNotFoundException(orderId));
    }

    private ReservationResult resultFor(StockReservation reservation) {
        Product product = productRepository.findById(reservation.getProductCode()).orElseThrow();
        return success(reservation.getOrderId(), reservation.getProductCode(),
                reservation.getQuantity(), product.getPrice(), 1);
    }
}