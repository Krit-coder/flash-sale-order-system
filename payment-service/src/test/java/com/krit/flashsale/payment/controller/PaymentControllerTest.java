package com.krit.flashsale.payment.controller;

import com.krit.flashsale.payment.entity.Payment;
import com.krit.flashsale.payment.repository.PaymentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
class PaymentControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean PaymentRepository paymentRepository;

    @Test
    @DisplayName("GET payment for an order: 200 with status and reference")
    void paymentFound() throws Exception {
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(
                Payment.succeeded(42L, new BigDecimal("79999.00"), "PAY-ABCDEF123456")));

        mockMvc.perform(get("/api/payments/order/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.paymentRef").value("PAY-ABCDEF123456"));
    }

    @Test
    @DisplayName("GET payment for an order without one: 404")
    void paymentMissing() throws Exception {
        when(paymentRepository.findByOrderId(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/payments/order/99"))
                .andExpect(status().isNotFound());
    }
}