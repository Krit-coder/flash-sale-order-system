package com.krit.flashsale.inventory.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    // oldest unpublished first (uses idx_outbox_unpublished)
    List<OutboxEvent> findTop100ByPublishedAtIsNullOrderByIdAsc();

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE OutboxEvent e SET e.publishedAt = LOCAL DATETIME WHERE e.id = :id")
    int markPublished(@Param("id") Long id);

    // one UPDATE + one commit for a whole batch of published events
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE OutboxEvent e SET e.publishedAt = LOCAL DATETIME WHERE e.id IN :ids")
    int markPublished(@Param("ids") List<Long> ids);
}
