package com.krit.flashsale.payment.messaging;

import com.krit.flashsale.payment.config.KafkaTopics;
import com.krit.flashsale.payment.entity.Payment;
import com.krit.flashsale.payment.event.PaymentCompletedEvent;
import com.krit.flashsale.payment.event.PaymentFailedEvent;
import com.krit.flashsale.payment.event.StockReservedEvent;
import com.krit.flashsale.payment.gateway.GatewayResult;
import com.krit.flashsale.payment.gateway.PaymentGateway;
import com.krit.flashsale.payment.outbox.OutboxService;
import com.krit.flashsale.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockReservedHandler {

    private final Inbox inbox;
    private final PaymentRepository paymentRepository;
    private final PaymentGateway paymentGateway;
    private final OutboxService outboxService;

    @Transactional
    public void handle(StockReservedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), StockReservedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        if (paymentRepository.existsByOrderId(event.orderId())) {
            log.warn("Order {} already has a payment, never charging twice", event.orderId());
            return;
        }

        GatewayResult result = paymentGateway.charge(event.orderId(), event.totalAmount());

        if (result.approved()) {
            Payment payment = paymentRepository.save(
                    Payment.succeeded(event.orderId(), event.totalAmount(), result.reference()));
            PaymentCompletedEvent completed = PaymentCompletedEvent.from(payment);
            outboxService.enqueue(KafkaTopics.PAYMENT_EVENTS, event.orderId(),
                    PaymentCompletedEvent.TYPE, completed.eventId(), completed);
            log.info("Order {}: payment {} SUCCEEDED ({})",
                    event.orderId(), payment.getPaymentRef(), payment.getAmount());
        } else {
            Payment payment = paymentRepository.save(
                    Payment.failed(event.orderId(), event.totalAmount(), result.reference(), result.declineReason()));
            PaymentFailedEvent failed = PaymentFailedEvent.from(payment);
            outboxService.enqueue(KafkaTopics.PAYMENT_EVENTS, event.orderId(),
                    PaymentFailedEvent.TYPE, failed.eventId(), failed);
            log.info("Order {}: payment FAILED ({})", event.orderId(), result.declineReason());
        }
    }
}