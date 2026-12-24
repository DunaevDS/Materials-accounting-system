package ru.example.materials.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ru.example.materials.config.OutboxProperties;
import ru.example.materials.domain.OutboxEvent;
import ru.example.materials.outbox.OutboxEventPublisher;
import ru.example.materials.outbox.OutboxRelay;
import ru.example.materials.repository.OutboxEventRepository;

@DisplayName("OutboxRelay: успешная публикация и обработка ошибок")
class OutboxRelayTest {

    private OutboxEventRepository repository;
    private OutboxEventPublisher publisher;
    private SimpleMeterRegistry meters;
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        repository = mock(OutboxEventRepository.class);
        publisher = mock(OutboxEventPublisher.class);
        meters = new SimpleMeterRegistry();
        relay = new OutboxRelay(repository, publisher, new OutboxProperties(2000, 50), meters);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static OutboxEvent event() {
        return new OutboxEvent("WriteOff", 5L, "WRITE_OFF_CREATED", "{\"writeOffId\":5}");
    }

    @Test
    @DisplayName("Успешная публикация помечает событие опубликованным и не планирует retry")
    void successfulPublishMarksEvent() {
        OutboxEvent event = event();
        when(repository.lockPending(any(Instant.class), anyInt())).thenReturn(List.of(event));

        relay.publishBatch();

        verify(publisher).publish(event);
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getAttempts()).isZero();
        verify(repository).lockPending(any(Instant.class), eq(50));
    }

    @Test
    @DisplayName("Ошибка публикации не роняет батч, а планирует retry и инкрементит счётчик ошибок")
    void failedPublishSchedulesRetry() {
        OutboxEvent event = event();
        when(repository.lockPending(any(Instant.class), anyInt())).thenReturn(List.of(event));
        doThrow(new IllegalStateException("publisher is down")).when(publisher).publish(event);

        relay.publishBatch();

        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isAfter(Instant.now());
        assertThat(meters.counter("outbox.publish.errors").count()).isEqualTo(1.0d);
    }

    @Test
    @DisplayName("Пустой батч: публикаций нет, исключений нет")
    void emptyBatchDoesNothing() {
        when(repository.lockPending(any(Instant.class), anyInt())).thenReturn(List.of());

        relay.publishBatch();

        verifyNoInteractions(publisher);
        assertThat(meters.counter("outbox.publish.errors").count()).isZero();
    }
}
