package com.krit.flashsale.order.service;

import com.krit.flashsale.order.config.KafkaTopics;
import com.krit.flashsale.order.dto.CreateOrderRequest;
import com.krit.flashsale.order.dto.OrderPlacementResult;
import com.krit.flashsale.order.entity.Order;
import com.krit.flashsale.order.entity.OrderStatus;
import com.krit.flashsale.order.event.OrderCreatedEvent;
import com.krit.flashsale.order.exception.IdempotencyKeyConflictException;
import com.krit.flashsale.order.exception.OrderNotFoundException;
import com.krit.flashsale.order.outbox.OutboxService;
import com.krit.flashsale.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest{

    private static final String KEY = "key-123";

    @Mock OrderRepository orderRepository;
    @Mock TransactionTemplate transactionTemplate;
    @Mock OutboxService outboxService;
    @Mock ApplicationEventPublisher eventPublisher;

    @InjectMocks OrderService orderService;

    private final CreateOrderRequest request = new CreateOrderRequest(1L, "IPHONE-17", 1);

    @BeforeEach
    void runTransactionCallbacksImmediately() {
        // The fake TransactionTemplate just runs the code it's given, with no real transaction
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
    }

    @Test
    @DisplayName("new key: saves a PENDING order and writes OrderCreated to the outbox")
    void newKeyCreatesOrderAndOutboxEvent() {
        when(orderRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            ReflectionTestUtils.setField(order, "id", 42L);   // pretend the DB assigned id 42
            return order;
        });

        OrderPlacementResult result = orderService.placeOrder(request, KEY);

        assertThat(result.replayed()).isFalse();
        assertThat(result.order().id()).isEqualTo(42L);
        assertThat(result.order().status()).isEqualTo(OrderStatus.PENDING);
        assertThat(result.order().orderNumber()).matches("FS-\\d{8}-[0-9A-F]{8}");

        ArgumentCaptor<OrderCreatedEvent> event = ArgumentCaptor.forClass(OrderCreatedEvent.class);
        verify(outboxService).enqueue(eq(KafkaTopics.ORDER_EVENTS), eq(42L),
                eq(OrderCreatedEvent.TYPE), anyString(), event.capture());
        assertThat(event.getValue().orderId()).isEqualTo(42L);
        assertThat(event.getValue().productCode()).isEqualTo("IPHONE-17");
        assertThat(event.getValue().quantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("same key + same body: returns the existing order, inserts nothing")
    void sameKeySameBodyIsReplayed() {
        Order existing = Order.create("FS-20261215-AAAAAAAA", 1L, "IPHONE-17", 1, KEY);
        when(orderRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        OrderPlacementResult result = orderService.placeOrder(request, KEY);

        assertThat(result.replayed()).isTrue();
        assertThat(result.order().orderNumber()).isEqualTo("FS-20261215-AAAAAAAA");
        verify(orderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(outboxService);          // no second OrderCreated event
    }

    @Test
    @DisplayName("same key + different body: 409 conflict")
    void sameKeyDifferentBodyConflicts() {
        Order existing = Order.create("FS-20261215-AAAAAAAA", 1L, "IPHONE-17", 2, KEY);
        when(orderRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> orderService.placeOrder(request, KEY))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }

    @Test
    @DisplayName("race: two requests with the same key, and the loser returns the winner's order")
    void concurrentDuplicateReturnsWinner() {
        Order winner = Order.create("FS-20261215-BBBBBBBB", 1L, "IPHONE-17", 1, KEY);
        when(orderRepository.findByIdempotencyKey(KEY))
                .thenReturn(Optional.empty())          // 1st lookup: nothing yet
                .thenReturn(Optional.of(winner));      // 2nd lookup: the other request won
        when(orderRepository.saveAndFlush(any(Order.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for uk_orders_idempotency_key"));

        OrderPlacementResult result = orderService.placeOrder(request, KEY);

        assertThat(result.replayed()).isTrue();
        assertThat(result.order().orderNumber()).isEqualTo("FS-20261215-BBBBBBBB");
        verifyNoInteractions(outboxService);
    }

    @Test
    @DisplayName("unknown order id: OrderNotFoundException")
    void unknownOrderThrows() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(99L))
                .isInstanceOf(OrderNotFoundException.class)
                .hasMessageContaining("99");
    }
}