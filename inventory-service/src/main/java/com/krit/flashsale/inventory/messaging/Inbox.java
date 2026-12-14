package com.krit.flashsale.inventory.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class Inbox {

    private final JdbcTemplate jdbcTemplate;

    /**
     * Records the event as processed.
     * @return true if this is the first time we see it; false if it's a duplicate.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean tryMarkProcessed(String eventId, String eventType) {
        int inserted = jdbcTemplate.update(
                "INSERT IGNORE INTO processed_events (event_id, event_type, processed_at) VALUES (?, ?, NOW(6))",
                eventId, eventType);
        return inserted == 1;
    }
}