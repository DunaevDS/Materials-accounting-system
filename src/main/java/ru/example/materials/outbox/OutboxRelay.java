package ru.example.materials.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ru.example.materials.config.OutboxProperties;
import ru.example.materials.repository.OutboxEventRepository;

/**
 * Публикация накопленных outbox-событий.
 */
@Service
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final OutboxEventRepository repository;
    private final OutboxEventPublisher publisher;
    private final int batchSize;
    private final Counter published;
    private final Counter errors;

    public OutboxRelay(OutboxEventRepository repository, OutboxEventPublisher publisher,
                       OutboxProperties properties, MeterRegistry meters) {
        this.repository = repository;
        this.publisher = publisher;
        this.batchSize = properties.batchSize();
        this.published = meters.counter("outbox.published");
        this.errors = meters.counter("outbox.publish.errors");
        Gauge.builder("outbox.pending", repository, OutboxEventRepository::countByPublishedAtIsNull).register(meters);
    }

    @Transactional
    public void publishBatch() {
        var pending = repository.lockPending(Instant.now(), batchSize);
        int successes = 0;
        for (var event : pending) {
            try {
                publisher.publish(event);
                event.markPublished();
                successes++;
            } catch (RuntimeException ex) {
                errors.increment();
                event.scheduleRetry();
                log.warn("outbox_publish_failed eventId={} attempts={}", event.getId(), event.getAttempts(), ex);
            }
        }
        if (!pending.isEmpty()) {
            int publishedCount = successes;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() {
                    published.increment(publishedCount);
                    log.info("outbox_batch_processed published={} retried={}", publishedCount, pending.size() - publishedCount);
                }
            });
        }
    }
}
