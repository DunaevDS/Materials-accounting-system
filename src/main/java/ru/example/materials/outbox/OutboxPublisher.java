package ru.example.materials.outbox;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Планировщик публикации outbox-событий.
 */
@Component
public class OutboxPublisher {
    private final OutboxRelay relay;

    public OutboxPublisher(OutboxRelay relay) { this.relay = relay; }

    // Внешнего брокера пока нет, поэтому таблицу outbox периодически разбирает планировщик
    // через заданный промежуток (по умолчанию 2 секунды, настраивается свойством).
    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:2000}")
    public void publish() { relay.publishBatch(); }
}
