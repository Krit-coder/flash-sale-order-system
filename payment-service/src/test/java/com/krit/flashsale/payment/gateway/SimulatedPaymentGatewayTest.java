package com.krit.flashsale.payment.gateway;

import com.krit.flashsale.payment.config.PaymentSimulationProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatedPaymentGatewayTest {

    private static final BigDecimal LIMIT = new BigDecimal("100000");

    private SimulatedPaymentGateway gatewayWithFailureRate(double failureRate) {
        return new SimulatedPaymentGateway(new PaymentSimulationProperties(failureRate, LIMIT, 0));
    }

    @Test
    @DisplayName("approves an amount below the limit, with a PAY- reference")
    void approvesBelowLimit() {
        GatewayResult result = gatewayWithFailureRate(0.0).charge(1L, new BigDecimal("79999.00"));

        assertThat(result.approved()).isTrue();
        assertThat(result.reference()).matches("PAY-[0-9A-F]{12}");
        assertThat(result.declineReason()).isNull();
    }

    @Test
    @DisplayName("declines an amount above the limit: AMOUNT_LIMIT_EXCEEDED")
    void declinesAboveLimit() {
        GatewayResult result = gatewayWithFailureRate(0.0).charge(1L, new BigDecimal("159998.00"));

        assertThat(result.approved()).isFalse();
        assertThat(result.declineReason()).isEqualTo("AMOUNT_LIMIT_EXCEEDED");
    }

    @ParameterizedTest(name = "exactly the limit ({0}) is approved")
    @ValueSource(strings = {"100000", "100000.00"})
    void exactlyTheLimitIsApproved(String amount) {
        // also proves compareTo is used: BigDecimal.equals would treat 100000 and 100000.00 differently
        assertThat(gatewayWithFailureRate(0.0).charge(1L, new BigDecimal(amount)).approved()).isTrue();
    }

    @Test
    @DisplayName("one paisa over the limit is declined")
    void onePaisaOverIsDeclined() {
        assertThat(gatewayWithFailureRate(0.0).charge(1L, new BigDecimal("100000.01")).approved()).isFalse();
    }

    @Test
    @DisplayName("failure rate 1.0: every payment is declined as CARD_DECLINED")
    void failureRateOneAlwaysDeclines() {
        GatewayResult result = gatewayWithFailureRate(1.0).charge(1L, new BigDecimal("999.00"));

        assertThat(result.approved()).isFalse();
        assertThat(result.declineReason()).isEqualTo("CARD_DECLINED");
    }

    @Test
    @DisplayName("failure rate 0.0: never declines randomly")
    void failureRateZeroNeverDeclines() {
        SimulatedPaymentGateway gateway = gatewayWithFailureRate(0.0);
        for (int i = 0; i < 100; i++) {
            assertThat(gateway.charge((long) i, new BigDecimal("999.00")).approved()).isTrue();
        }
    }
}