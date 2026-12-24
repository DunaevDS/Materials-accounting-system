package ru.example.materials.outbox;

import ru.example.materials.domain.OutboxEvent;

/**
 * Публикация outbox-события.
 */
public interface OutboxEventPublisher {
    void publish(OutboxEvent event);
}
