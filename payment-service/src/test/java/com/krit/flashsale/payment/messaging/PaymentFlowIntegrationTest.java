package com.krit.flashsale.payment.messaging;

import com.krit.flashsale.payment.TestcontainersConfiguration;
import com.krit.flashsale.payment.config.KafkaTopics;
import com.krit.flashsale.payment.entity.Payment;
import com.krit.flashsale.payment.entity.PaymentStatus;
import com.krit.flashsale.payment.event.PaymentCompletedEvent;
import com.krit.flashsale.payment.event.PaymentFailedEvent;
import com.krit.flashsale.payment.event.StockReservedEvent;
import com.krit.flashsale.payment.repository.PaymentRepository;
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

@SpringBootTest(properties = {
        "payment.simulation.failure-rate=0.0",          // no random declines: results are deterministic
        "payment.simulation.processing-delay-ms=0"      // no fake bank delay in tests
})
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PaymentFlowIntegrationTest {

    // matches payment's StockReservedEvent (eventId, orderId, totalAmount); extra fields are ignored
    private static final String STOCK_RESERVED_JSON =
            """
            {"eventId":"%s","orderId":%d,"productCode":"IPHONE-17","quantity":1,"unitPrice":%s,"totalAmount":%s}
            """;

    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired PaymentRepository paymentRepository;
    @Autowired KafkaContainer kafka;

    @Test
    @DisplayName("amount under the limit: payment SUCCEEDED, PaymentCompleted published once")
    void approvedPayment() throws Exception {
        long orderId = 600_001L;
        publish(StockReservedEvent.TYPE, orderId, newId(), "79999.00");

        Payment payment = awaitPayment(orderId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getPaymentRef()).matches("PAY-[0-9A-F]{12}");
        assertThat(payment.getFailureReason()).isNull();

        List<ConsumerRecord<String, String>> events = messagesFor(KafkaTopics.PAYMENT_EVENTS, orderId);
        assertThat(events).hasSize(1);
        assertThat(header(events.get(0), "eventType")).isEqualTo(PaymentCompletedEvent.TYPE);
        assertThat(events.get(0).value()).contains(payment.getPaymentRef());
    }

    @Test
    @DisplayName("amount over 100000: payment FAILED (AMOUNT_LIMIT_EXCEEDED), PaymentFailed published")
    void declinedPayment() throws Exception {
        long orderId = 600_002L;
        publish(StockReservedEvent.TYPE, orderId, newId(), "159998.00");

        Payment payment = awaitPayment(orderId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("AMOUNT_LIMIT_EXCEEDED");

        List<ConsumerRecord<String, String>> events = messagesFor(KafkaTopics.PAYMENT_EVENTS, orderId);
        assertThat(events).hasSize(1);
        assertThat(header(events.get(0), "eventType")).isEqualTo(PaymentFailedEvent.TYPE);
        assertThat(events.get(0).value()).contains("AMOUNT_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("same event delivered twice: customer charged once (inbox)")
    void duplicateEventChargesOnce() throws Exception {
        long orderId = 600_003L;
        String eventId = newId();
        publish(StockReservedEvent.TYPE, orderId, eventId, "999.00");
        publish(StockReservedEvent.TYPE, orderId, eventId, "999.00");      // Kafka redelivery

        awaitPayment(orderId);
        assertThat(messagesFor(KafkaTopics.PAYMENT_EVENTS, orderId)).hasSize(1);
    }

    @Test
    @DisplayName("two different events for the same order: still charged once (existsByOrderId guard)")
    void sameOrderTwiceChargesOnce() throws Exception {
        long orderId = 600_004L;
        publish(StockReservedEvent.TYPE, orderId, newId(), "999.00");
        publish(StockReservedEvent.TYPE, orderId, newId(), "999.00");      // different eventId

        awaitPayment(orderId);
        assertThat(messagesFor(KafkaTopics.PAYMENT_EVENTS, orderId)).hasSize(1);
    }

    @Test
    @DisplayName("invalid event (amount 0): sent to the DLT, no payment")
    void invalidEventGoesToDlt() throws Exception {
        long orderId = 600_005L;
        publish(StockReservedEvent.TYPE, orderId, newId(), "0");

        assertThat(messagesFor(KafkaTopics.INVENTORY_EVENTS_DLT, orderId)).hasSize(1);
        assertThat(paymentRepository.findByOrderId(orderId)).isEmpty();
    }

    @Test
    @DisplayName("other inventory event types are ignored")
    void otherEventTypesAreIgnored() throws Exception {
        long orderId = 600_006L;
        publish("StockReservationFailed", orderId, newId(), "999.00");

        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(5))
                .until(() -> paymentRepository.findByOrderId(orderId).isEmpty());
    }

    // --- helpers ---

    private Payment awaitPayment(long orderId) {
        return await().atMost(Duration.ofSeconds(20))
                .until(() -> paymentRepository.findByOrderId(orderId), Optional::isPresent)
                .orElseThrow();
    }

    private void publish(String eventType, long orderId, String eventId, String amount) throws Exception {
        String json = STOCK_RESERVED_JSON.formatted(eventId, orderId, amount, amount);
        ProducerRecord<String, String> record =
                new ProducerRecord<>(KafkaTopics.INVENTORY_EVENTS, String.valueOf(orderId), json);
        record.headers().add("eventType", eventType.getBytes(StandardCharsets.UTF_8));
        record.headers().add("eventId", eventId.getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(record).get(10, TimeUnit.SECONDS);
    }

    /** Reads a topic and returns this order's messages; keeps listening 2 s after a hit to catch duplicates. */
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