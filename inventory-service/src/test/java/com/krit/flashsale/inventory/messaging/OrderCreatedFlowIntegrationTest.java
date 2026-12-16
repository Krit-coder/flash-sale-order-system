package com.krit.flashsale.inventory.messaging;

import com.krit.flashsale.inventory.TestcontainersConfiguration;
import com.krit.flashsale.inventory.config.KafkaTopics;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.entity.StockReservation;
import com.krit.flashsale.inventory.event.OrderCreatedEvent;
import com.krit.flashsale.inventory.event.StockReservationFailedEvent;
import com.krit.flashsale.inventory.event.StockReservedEvent;
import com.krit.flashsale.inventory.repository.ProductRepository;
import com.krit.flashsale.inventory.repository.StockReservationRepository;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.kafka.KafkaContainer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(properties = "inventory.reservation.strategy=ATOMIC")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class OrderCreatedFlowIntegrationTest {

    // matches inventory's OrderCreatedEvent
    private static final String ORDER_CREATED_JSON =
            """
            {"eventId":"%s","orderId":%d,"orderNumber":"FS-TEST","userId":1,"productCode":"%s","quantity":%d}
            """;
    private static final String SKU = "IT-ORDER";
    private static final int STOCK = 10;

    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired ProductRepository productRepository;
    @Autowired StockReservationRepository reservationRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired KafkaContainer kafka;

    @BeforeEach
    void freshProduct() {
        jdbc.update("DELETE FROM stock_reservations WHERE product_code = ?", SKU);
        jdbc.update("DELETE FROM products WHERE product_code = ?", SKU);
        productRepository.save(Product.create(SKU, "Order flow product", new BigDecimal("999.00"), STOCK));
    }

    @Test
    @DisplayName("OrderCreated in stock: reservation RESERVED, StockReserved published")
    void inStockOrderIsReserved() throws Exception {
        long orderId = 810_001L;
        publish(orderId, newId(), 2);

        await().atMost(Duration.ofSeconds(20))
                .until(() -> statusOf(orderId) == ReservationStatus.RESERVED);

        List<ConsumerRecord<String, String>> events = messagesFor(KafkaTopics.INVENTORY_EVENTS, orderId);
        assertThat(events).hasSize(1);
        assertThat(header(events.get(0), "eventType")).isEqualTo(StockReservedEvent.TYPE);
        assertThat(events.get(0).value()).contains("1998");      // 999.00 x 2
    }

    @Test
    @DisplayName("OrderCreated sold out: StockReservationFailed (SOLD_OUT), no reservation")
    void soldOutOrderFails() throws Exception {
        long orderId = 810_002L;
        publish(orderId, newId(), STOCK + 1);

        List<ConsumerRecord<String, String>> events = messagesFor(KafkaTopics.INVENTORY_EVENTS, orderId);
        assertThat(events).hasSize(1);
        assertThat(header(events.get(0), "eventType")).isEqualTo(StockReservationFailedEvent.TYPE);
        assertThat(events.get(0).value()).contains("SOLD_OUT");
        assertThat(reservationRepository.findByOrderId(orderId)).isEmpty();
    }

    @Test
    @DisplayName("same OrderCreated delivered twice: stock taken once, one event")
    void duplicateOrderCreatedIsProcessedOnce() throws Exception {
        long orderId = 810_003L;
        String eventId = newId();
        publish(orderId, eventId, 2);
        publish(orderId, eventId, 2);

        assertThat(messagesFor(KafkaTopics.INVENTORY_EVENTS, orderId)).hasSize(1);
        assertThat(productRepository.findById(SKU).orElseThrow().getAvailableQty()).isEqualTo(STOCK - 2);
    }

    @Test
    @DisplayName("invalid OrderCreated (quantity 0): sent to the DLT")
    void invalidEventGoesToDlt() throws Exception {
        long orderId = 810_004L;
        publish(orderId, newId(), 0);

        assertThat(messagesFor(KafkaTopics.ORDER_EVENTS_DLT, orderId)).hasSize(1);
        assertThat(reservationRepository.findByOrderId(orderId)).isEmpty();
    }

    // --- helpers ---

    private void publish(long orderId, String eventId, int quantity) throws Exception {
        String json = ORDER_CREATED_JSON.formatted(eventId, orderId, SKU, quantity);
        ProducerRecord<String, String> record =
                new ProducerRecord<>(KafkaTopics.ORDER_EVENTS, String.valueOf(orderId), json);
        record.headers().add("eventType", OrderCreatedEvent.TYPE.getBytes(StandardCharsets.UTF_8));
        record.headers().add("eventId", eventId.getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(record).get(10, TimeUnit.SECONDS);
    }

    private ReservationStatus statusOf(long orderId) {
        return reservationRepository.findByOrderId(orderId).map(StockReservation::getStatus).orElse(null);
    }

    private List<ConsumerRecord<String, String>> messagesFor(String topic, long orderId) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = testConsumer()) {
            consumer.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + 20_000;
            long stopAt = deadline;
            while (System.currentTimeMillis() < stopAt) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    if (String.valueOf(orderId).equals(record.key())) {
                        found.add(record);
                        stopAt = Math.min(deadline, System.currentTimeMillis() + 2_000);
                    }
                }
            }
        }
        return found;
    }

    private KafkaConsumer<String, String> testConsumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}