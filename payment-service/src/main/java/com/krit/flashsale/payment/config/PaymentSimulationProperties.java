package com.krit.flashsale.payment.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

@Validated
@ConfigurationProperties(prefix = "payment.simulation")
public record PaymentSimulationProperties(

        @DecimalMin("0.0") @DecimalMax("1.0")
        double failureRate,                // YAML: failure-rate

        @NotNull @Positive
        BigDecimal declineAboveAmount,     // YAML: decline-above-amount

        @PositiveOrZero
        long processingDelayMs             // YAML: processing-delay-ms
) {}