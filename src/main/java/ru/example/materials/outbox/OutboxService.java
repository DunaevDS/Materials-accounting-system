package ru.example.materials.outbox;

import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.example.materials.domain.OutboxEvent;
import ru.example.materials.repository.OutboxEventRepository;
import tools.jackson.databind.ObjectMapper;

/**
 * Запись события в outbox внутри текущей транзакции.
 */
@Service
public class OutboxService {
    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxService(OutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /**
     * MANDATORY гарантирует атомарность: событие пишется только в транзакции бизнес-операции
     * и откатывается вместе с ней.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String aggregateType, Long aggregateId, String eventType, Map<String, Object> payload) {
        repository.save(new OutboxEvent(aggregateType, aggregateId, eventType, objectMapper.writeValueAsString(payload)));
    }
}
