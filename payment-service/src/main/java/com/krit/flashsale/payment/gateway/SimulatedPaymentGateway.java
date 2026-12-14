package com.krit.flashsale.payment.gateway;

import com.krit.flashsale.payment.config.PaymentSimulationProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
@RequiredArgsConstructor
public class SimulatedPaymentGateway implements PaymentGateway {

    private final PaymentSimulationProperties properties;

    @Override
    public GatewayResult charge(Long orderId, BigDecimal amount) {
        simulateNetworkDelay();
        String reference = "PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();

        if (amount.compareTo(properties.declineAboveAmount()) > 0) {
            return GatewayResult.declined(reference, "AMOUNT_LIMIT_EXCEEDED");
        }
        if (ThreadLocalRandom.current().nextDouble() < properties.failureRate()) {
            return GatewayResult.declined(reference, "CARD_DECLINED");
        }
        return GatewayResult.approved(reference);
    }

    private void simulateNetworkDelay() {
        try {
            Thread.sleep(properties.processingDelayMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // keep the interrupt flag; never swallow it
        }
    }
}