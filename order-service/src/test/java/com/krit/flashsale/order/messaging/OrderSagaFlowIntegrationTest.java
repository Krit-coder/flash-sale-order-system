package com.krit.flashsale.order.messaging;

import com.krit.flashsale.order.TestcontainersConfiguration;
import com.krit.flashsale.order.config.KafkaTopics;
import com.krit.flashsale.order.dto.CreateOrderRequest;
import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.entity.OrderStatus;
import com.krit.flashsale.order.event.OrderCreatedEvent;
import com.krit.flashsale.order.repository.OrderRepository;
import com.krit.flashsale.order.service.OrderService;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.kafka.KafkaContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class OrderSagaFlowIntegrationTest {

    // ↓ must match your real event type names and JSON (see 10.21)
    private static final String STOCK_RESERVED = "StockReserved";
    private static final String PAYMENT_COMPLETED = "PaymentCompleted";
    private static final String PAYMENT_FAILED = "PaymentFailed";
    private static final String STOCK_RESERVED_JSON =
            """
            {"eventId":"%s","orderId":%d,"productCode":"IPHONE-17","quantity":1,"unitPrice":79999.00,"totalAmount":79999.00}
            """;
    private static final String PAYMENT_COMPLETED_JSON =
            """
            {"eventId":"%s","orderId":%d,"paymentRef":"PAY-TEST","amount":79999.00}
            """;
    private static final String PAYMENT_FAILED_JSON =
            """
            {"eventId":"%s","orderId":%d,"paymentRef":"PAY-TEST","amount":79999.00,"reason":"CARD_DECLINED"}
            """;

    @Autowired OrderService orderService;
    @Autowired OrderRepository orderRepository;
    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired KafkaContainer kafka;                       // the Testcontainers bean, for its address

    @Test
    @DisplayName("outbox: placing an order publishes OrderCreated to order-events")
    void placedOrderIsPublishedThroughOutbox() {
        long orderId = placeOrder();

        try (KafkaConsumer<String, String> consumer = testConsumer()) {
            consumer.subscribe(List.of(KafkaTopics.ORDER_EVENTS));
            List<ConsumerRecord<String, String>> received = new ArrayList<>();

            await().atMost(Duration.ofSeconds(20)).pollInSameThread().untilAsserted(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(received::add);
                assertThat(received).anySatisfy(record -> {
                    assertThat(record.key()).isEqualTo(String.valueOf(orderId));
                    assertThat(header(record, "eventType")).isEqualTo(OrderCreatedEvent.TYPE);
                    assertThat(record.value()).contains("IPHONE-17");
                });
            });
        }
    }

    @Test
    @DisplayName("Saga: StockReserved -> AWAITING_PAYMENT, PaymentFailed -> CANCELLED")
    void paymentFailureCancelsOrder() throws Exception {
        long orderId = placeOrder();

        publish(KafkaTopics.INVENTORY_EVENTS, orderId, STOCK_RESERVED, STOCK_RESERVED_JSON);
        await().atMost(Duration.ofSeconds(20))
                .until(() -> statusOf(orderId) == OrderStatus.AWAITING_PAYMENT);

        publish(KafkaTopics.PAYMENT_EVENTS, orderId, PAYMENT_FAILED, PAYMENT_FAILED_JSON);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            Order order = orderRepository.findById(orderId).orElseThrow();
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
            assertThat(order.getFailureReason()).isEqualTo("CARD_DECLINED");
        });
    }

    @Test
    @DisplayName("out of order: PaymentCompleted arrives BEFORE StockReserved, still ends CONFIRMED")
    void outOfOrderEventsStillConverge() throws Exception {
        long orderId = placeOrder();

        // payment first: the order is still PENDING, so the handler throws OrderNotReadyException and Kafka retries
        publish(KafkaTopics.PAYMENT_EVENTS, orderId, PAYMENT_COMPLETED, PAYMENT_COMPLETED_JSON);
        publish(KafkaTopics.INVENTORY_EVENTS, orderId, STOCK_RESERVED, STOCK_RESERVED_JSON);

        await().atMost(Duration.ofSeconds(30))
                .until(() -> statusOf(orderId) == OrderStatus.CONFIRMED);
    }

    // --- helpers ---

    private long placeOrder() {
        return orderService.placeOrder(new CreateOrderRequest(1L, "IPHONE-17", 1), UUID.randomUUID().toString())
                .order().id();
    }

    private OrderStatus statusOf(long orderId) {
        return orderRepository.findById(orderId).map(Order::getStatus).orElse(null);
    }

    private void publish(String topic, long orderId, String eventType, String jsonTemplate) throws Exception {
        String eventId = UUID.randomUUID().toString();
        ProducerRecord<String, String> record =
                new ProducerRecord<>(topic, String.valueOf(orderId), jsonTemplate.formatted(eventId, orderId));
        record.headers().add("eventType", eventType.getBytes(StandardCharsets.UTF_8));
        record.headers().add("eventId", eventId.getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(record).get(10, TimeUnit.SECONDS);
    }

    private KafkaConsumer<String, String> testConsumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),   // own group: sees every message
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}