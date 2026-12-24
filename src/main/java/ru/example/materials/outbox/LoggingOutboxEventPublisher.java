package ru.example.materials.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ru.example.materials.domain.OutboxEvent;

/**
 * Публикатор outbox-событий: пишет событие в лог и увеличивает счётчик {@code outbox.publish.logged}.
 */
@Component
public class LoggingOutboxEventPublisher implements OutboxEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(LoggingOutboxEventPublisher.class);
    private final MeterRegistry meters;

    public LoggingOutboxEventPublisher(MeterRegistry meters) { this.meters = meters; }

    @Override
    public void publish(OutboxEvent event) {
        // Внешнего потребителя пока нет, поэтому публикация — это запись события в лог со всеми основными полями.
        log.atInfo().addKeyValue("eventType", event.getEventType()).addKeyValue("aggregateId", event.getAggregateId())
                .addKeyValue("eventId", event.getId()).addKeyValue("payload", event.getPayload()).log("outbox_event");
        meters.counter("outbox.publish.logged").increment();
    }
}
