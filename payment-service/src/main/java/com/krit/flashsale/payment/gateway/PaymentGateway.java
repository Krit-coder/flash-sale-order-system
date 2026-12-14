package com.krit.flashsale.payment.gateway;

import java.math.BigDecimal;

public interface PaymentGateway {
    GatewayResult charge(Long orderId, BigDecimal amount);
}