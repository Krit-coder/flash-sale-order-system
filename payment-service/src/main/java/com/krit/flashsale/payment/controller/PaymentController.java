package com.krit.flashsale.payment.controller;

import com.krit.flashsale.payment.dto.PaymentResponse;
import com.krit.flashsale.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentRepository paymentRepository;

    // 200 with the payment, or 404 if this order has no payment yet
    @GetMapping("/order/{orderId}")
    public ResponseEntity<PaymentResponse> getByOrder(@PathVariable Long orderId) {
        return ResponseEntity.of(paymentRepository.findByOrderId(orderId).map(PaymentResponse::from));
    }
}