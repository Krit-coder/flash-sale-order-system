package com.krit.flashsale.inventory.messaging;

import com.krit.flashsale.inventory.TestcontainersConfiguration;
import com.krit.flashsale.inventory.config.KafkaTopics;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.entity.StockReservation;
import com.krit.flashsale.inventory.repository.ProductRepository;
import com.krit.flashsale.inventory.repository.StockReservationRepository;
import com.krit.flashsale.inventory.service.ReservationService;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(properties = "inventory.reservation.strategy=ATOMIC")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PaymentOutcomeFlowIntegrationTest {

    // ↓ must match your real event type names and JSON (see 10.21)
    private static final String PAYMENT_COMPLETED = "PaymentCompleted";
    private static final String PAYMENT_FAILED = "PaymentFailed";
    private static final String COMPLETED_JSON =
            """
            {"eventId":"%s","orderId":%d,"paymentRef":"PAY-TEST","amount":1998.00}
            """;
    private static final String FAILED_JSON =
            """
            {"eventId":"%s","orderId":%d,"paymentRef":"PAY-TEST","amount":1998.00,"reason":"CARD_DECLINED"}
            """;

    private static final String SKU = "IT-SAGA";
    private static final int STOCK = 10;

    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired ReservationService reservationService;
    @Autowired ProductRepository productRepository;
    @Autowired StockReservationRepository reservationRepository;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void freshProduct() {
        jdbc.update("DELETE FROM stock_reservations WHERE product_code = ?", SKU);
        jdbc.update("DELETE FROM products WHERE product_code = ?", SKU);
        productRepository.save(Product.create(SKU, "Saga test product", new BigDecimal("999.00"), STOCK));
    }

    @Test
    @DisplayName("PaymentFailed: reservation RELEASED, stock returned (compensation)")
    void paymentFailedReleasesStock() throws Exception {
        long orderId = 800_001L;
        assertThat(reservationService.reserve(orderId, SKU, 2).success()).isTrue();   // available 8, reserved 2

        String eventId = UUID.randomUUID().toString();
        publish(orderId, PAYMENT_FAILED, eventId, FAILED_JSON.formatted(eventId, orderId));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(statusOf(orderId)).isEqualTo(ReservationStatus.RELEASED);
            Product product = productRepository.findById(SKU).orElseThrow();
            assertThat(product.getAvailableQty()).isEqualTo(STOCK);     // back to 10
            assertThat(product.getReservedQty()).isZero();
        });
    }

    @Test
    @DisplayName("PaymentCompleted: reservation COMMITTED, units stay sold")
    void paymentCompletedCommitsStock() throws Exception {
        long orderId = 800_002L;
        reservationService.reserve(orderId, SKU, 2);

        String eventId = UUID.randomUUID().toString();
        publish(orderId, PAYMENT_COMPLETED, eventId, COMPLETED_JSON.formatted(eventId, orderId));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(statusOf(orderId)).isEqualTo(ReservationStatus.COMMITTED);
            Product product = productRepository.findById(SKU).orElseThrow();
            assertThat(product.getAvailableQty()).isEqualTo(STOCK - 2);  // NOT returned
            assertThat(product.getReservedQty()).isZero();
        });
    }

    @Test
    @DisplayName("same PaymentFailed delivered twice: stock released only once")
    void duplicateEventIsProcessedOnce() throws Exception {
        long orderId = 800_003L;
        reservationService.reserve(orderId, SKU, 2);

        String eventId = UUID.randomUUID().toString();                // SAME id both times
        String json = FAILED_JSON.formatted(eventId, orderId);
        publish(orderId, PAYMENT_FAILED, eventId, json);
        publish(orderId, PAYMENT_FAILED, eventId, json);              // Kafka redelivery simulated

        // wait for the release, then check it STAYS at 10 for 3 seconds (never 12)
        await().atMost(Duration.ofSeconds(20))
                .until(() -> statusOf(orderId) == ReservationStatus.RELEASED);
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(5))
                .until(() -> productRepository.findById(SKU).orElseThrow().getAvailableQty() == STOCK);
    }

    // --- helpers ---

    private ReservationStatus statusOf(long orderId) {
        return reservationRepository.findByOrderId(orderId)
                .map(StockReservation::getStatus)
                .orElse(null);
    }

    private void publish(long orderId, String eventType, String eventId, String json) throws Exception {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(KafkaTopics.PAYMENT_EVENTS, String.valueOf(orderId), json);
        record.headers().add("eventType", eventType.getBytes(StandardCharsets.UTF_8));
        record.headers().add("eventId", eventId.getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(record).get(10, TimeUnit.SECONDS);       // wait until Kafka confirms
    }
}