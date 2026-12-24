package ru.example.materials.repository;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.example.materials.domain.OutboxEvent;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    /**
     * Захватывает пачку неопубликованных событий.
     */
    @Query(value = """
            select * from outbox_events
            where published_at is null and next_attempt_at <= :now
            order by id
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<OutboxEvent> lockPending(@Param("now") Instant now, @Param("limit") int limit);

    long countByPublishedAtIsNull();
}
