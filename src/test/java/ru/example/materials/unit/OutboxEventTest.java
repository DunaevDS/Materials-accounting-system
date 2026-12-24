package ru.example.materials.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import ru.example.materials.domain.OutboxEvent;

@DisplayName("OutboxEvent: публикация и retry")
class OutboxEventTest {

    private static OutboxEvent event() {
        return new OutboxEvent("WriteOff", 10L, "WRITE_OFF_CREATED", "{\"writeOffId\":10}");
    }

    @Test
    @DisplayName("Новое событие не опубликовано, attempts=0, nextAttemptAt не в будущем")
    void newEventIsPending() {
        Instant before = Instant.now();
        OutboxEvent event = event();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isZero();
        assertThat(event.getAggregateType()).isEqualTo("WriteOff");
        assertThat(event.getAggregateId()).isEqualTo(10L);
        assertThat(event.getEventType()).isEqualTo("WRITE_OFF_CREATED");
        assertThat(event.getNextAttemptAt()).isNotNull();
        assertThat(event.getNextAttemptAt()).isAfterOrEqualTo(before);
    }

    @Test
    @DisplayName("markPublished проставляет publishedAt")
    void markPublishedSetsTimestamp() {
        OutboxEvent event = event();

        event.markPublished();

        assertThat(event.getPublishedAt()).isNotNull();
    }

    @Test
    @DisplayName("scheduleRetry увеличивает attempts и сдвигает nextAttemptAt в будущее")
    void scheduleRetryIncrementsAttemptsAndMovesNextAttempt() {
        OutboxEvent event = event();
        Instant previous = event.getNextAttemptAt();

        event.scheduleRetry();

        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isAfter(Instant.now());
        assertThat(event.getNextAttemptAt()).isAfter(previous);

        Instant afterFirst = event.getNextAttemptAt();
        event.scheduleRetry();

        assertThat(event.getAttempts()).isEqualTo(2);
        assertThat(event.getNextAttemptAt()).isAfter(afterFirst);
        assertThat(event.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(1));
    }

    @Test
    @DisplayName("Задержка retry ограничена сверху (не более 256 секунд)")
    void retryDelayIsCapped() {
        OutboxEvent event = event();
        ReflectionTestUtils.setField(event, "attempts", Integer.MAX_VALUE - 1);

        event.scheduleRetry();

        assertThat(event.getAttempts()).isEqualTo(Integer.MAX_VALUE);
        assertThat(event.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(200));
        assertThat(event.getNextAttemptAt()).isBefore(Instant.now().plusSeconds(300));
    }
}
