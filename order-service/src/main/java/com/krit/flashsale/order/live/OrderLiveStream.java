package com.krit.flashsale.order.live;

import com.krit.flashsale.order.dto.OrderResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Component
public class OrderLiveStream {

    private static final long TIMEOUT_MS = Duration.ofMinutes(30).toMillis();

    // many Kafka threads send, browsers connect/disconnect at any time: thread-safe list
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));

        send(emitter, SseEmitter.event().name("connected").data("ok"));
        log.info("Live stream client connected ({} open)", emitters.size());
        return emitter;
    }

    // Runs only if the transaction that changed the order COMMITTED
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderChanged(OrderChanged change) {
        OrderResponse order = change.order();
        for (SseEmitter emitter : emitters) {
            send(emitter, SseEmitter.event()
                    .name("order")
                    .id(String.valueOf(order.id()))
                    .data(order));                     // serialized to JSON
        }
    }

    // Keeps idle connections alive through proxies and detects closed browsers
    @Scheduled(fixedRate = 15_000)
    public void heartbeat() {
        for (SseEmitter emitter : emitters) {
            send(emitter, SseEmitter.event().comment("ping"));
        }
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            emitters.remove(emitter);                  // browser tab closed: forget it
        }
    }
}