package com.krit.flashsale.order.controller;

import com.krit.flashsale.order.dto.OrderPlacementResult;
import com.krit.flashsale.order.dto.OrderResponse;
import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.exception.IdempotencyKeyConflictException;
import com.krit.flashsale.order.exception.OrderNotFoundException;
import com.krit.flashsale.order.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
class OrderControllerTest {

    private static final String VALID_BODY = """
            {"userId": 1, "productCode": "IPHONE-17", "quantity": 1}
            """;

    @Autowired MockMvc mockMvc;
    @MockitoBean OrderService orderService;

    private OrderResponse sampleOrder() {
        Order order = Order.create("FS-20261216-ABCDEF12", 1L, "IPHONE-17", 1, "key-1");
        ReflectionTestUtils.setField(order, "id", 42L);
        return OrderResponse.from(order);
    }

    @Test
    @DisplayName("POST new order: 202 + Location + Idempotent-Replayed=false")
    void placeOrderReturns202() throws Exception {
        when(orderService.placeOrder(any(), eq("key-1")))
                .thenReturn(new OrderPlacementResult(sampleOrder(), false));

        mockMvc.perform(post("/api/orders")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", endsWith("/api/orders/42")))
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.orderNumber").value("FS-20261216-ABCDEF12"));
    }

    @Test
    @DisplayName("POST replay: Idempotent-Replayed=true")
    void replayIsFlagged() throws Exception {
        when(orderService.placeOrder(any(), eq("key-1")))
                .thenReturn(new OrderPlacementResult(sampleOrder(), true));

        mockMvc.perform(post("/api/orders")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(header().string("Idempotent-Replayed", "true"));
    }

    @Test
    @DisplayName("POST without Idempotency-Key: 400, service never called")
    void missingKeyIsRejected() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("POST quantity 0: 400 with errors.quantity")
    void invalidBodyReturnsFieldErrors() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": 1, "productCode": "IPHONE-17", "quantity": 0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.quantity").exists());

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("POST same key, different body: 409")
    void keyConflictReturns409() throws Exception {
        when(orderService.placeOrder(any(), eq("key-1")))
                .thenThrow(new IdempotencyKeyConflictException("key-1"));

        mockMvc.perform(post("/api/orders")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("GET unknown order: 404 ProblemDetail")
    void unknownOrderReturns404() throws Exception {
        when(orderService.getOrder(99L)).thenThrow(new OrderNotFoundException(99L));

        mockMvc.perform(get("/api/orders/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
}