package com.krit.flashsale.inventory.messaging;

import com.krit.flashsale.inventory.entity.ReservationStatus;
import com.krit.flashsale.inventory.event.PaymentCompletedEvent;
import com.krit.flashsale.inventory.event.PaymentFailedEvent;
import com.krit.flashsale.inventory.service.ReservationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventHandler {

    private final Inbox inbox;
    private final ReservationService reservationService;

    @Transactional
    public void handlePaymentCompleted(PaymentCompletedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), PaymentCompletedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        ReservationStatus status = reservationService.commit(event.orderId());
        log.info("Order {}: reservation {} (payment {})", event.orderId(), status, event.paymentRef());
    }

    @Transactional
    public void handlePaymentFailed(PaymentFailedEvent event) {
        if (!inbox.tryMarkProcessed(event.eventId(), PaymentFailedEvent.TYPE)) {
            log.info("Event {} already processed, skipping", event.eventId());
            return;
        }
        // COMPENSATION: undo the reservation so the units go back on sale
        ReservationStatus status = reservationService.release(event.orderId());
        log.info("Order {}: reservation {} after payment failure ({}), stock back on sale",
                event.orderId(), status, event.reason());
    }
}