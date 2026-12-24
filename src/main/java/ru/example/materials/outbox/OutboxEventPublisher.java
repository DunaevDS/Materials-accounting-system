package ru.example.materials.outbox;

import ru.example.materials.domain.OutboxEvent;

/**
 * Публикация outbox-события.
 * Интерфейс отделяет relay от транспорта: логирование можно заменить на Kafka/HTTP без правки relay.
 */
public interface OutboxEventPublisher {
    void publish(OutboxEvent event);
}
