package ru.example.materials.service;

import io.micrometer.core.instrument.MeterRegistry;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import org.hibernate.Hibernate;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.example.materials.domain.WriteOff;
import ru.example.materials.domain.WriteOffStatus;
import ru.example.materials.outbox.OutboxService;
import ru.example.materials.repository.MaterialRepository;
import ru.example.materials.repository.WriteOffRepository;
import ru.example.materials.service.exception.*;
import ru.example.materials.web.dto.CreateWriteOffRequest;

/**
 * Сервис списаний: создание заявки, смена статусов и учёт остатка.
 */
@Service
public class WriteOffService {
    private static final Logger log = LoggerFactory.getLogger(WriteOffService.class);
    private static final String IDEMPOTENCY_CONSTRAINT = "uq_write_offs_idempotency_key";
    private final WriteOffRepository writeOffs;
    private final MaterialRepository materials;
    private final OutboxService outbox;
    private final MeterRegistry meters;
    private final TransactionTemplate transactions;

    public WriteOffService(WriteOffRepository writeOffs, MaterialRepository materials, OutboxService outbox,
                           MeterRegistry meters, PlatformTransactionManager transactionManager) {
        this.writeOffs = writeOffs;
        this.materials = materials;
        this.outbox = outbox;
        this.meters = meters;
        this.transactions = new TransactionTemplate(transactionManager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record CreateWriteOffResult(WriteOff writeOff, boolean replayed) {}

    public CreateWriteOffResult create(CreateWriteOffRequest command, String username, String idempotencyKey) {
        String hash = requestHash(command);
        try {
            return transactions.execute(status -> doCreate(command, username, idempotencyKey, hash));
        } catch (DataIntegrityViolationException conflict) {
            if (!isIdempotencyConflict(conflict)) { throw conflict; }
            return transactions.execute(status -> replay(writeOffs.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> conflict), username, hash));
        }
    }

    private CreateWriteOffResult doCreate(CreateWriteOffRequest command, String username, String key, String hash) {
        var existing = writeOffs.findByIdempotencyKey(key);
        if (existing.isPresent()) { return replay(existing.get(), username, hash); }

        var material = materials.findById(command.materialId()).orElseThrow(WriteOffService::materialNotFound);
        var cost = command.quantity().multiply(material.getUnitPrice()).setScale(4, RoundingMode.HALF_UP);
        if (cost.precision() > 19) {
            failed("total_cost_overflow");
            throw new BadRequestException("Итоговая стоимость превышает допустимую величину");
        }
        var writeOff = writeOffs.saveAndFlush(new WriteOff(material, command.quantity(), material.getUnitPrice(),
                cost, key, hash, username));
        appendEvent(writeOff, "WRITE_OFF_CREATED", username);
        afterCommit(() -> {
            meters.counter("writeoffs.created").increment();
            log.info("write_off_created writeOffId={} materialId={} quantity={} totalCost={} requester={}",
                    writeOff.getId(), material.getId(), writeOff.getQuantity(), cost, username);
        });
        return new CreateWriteOffResult(writeOff, false);
    }

    private CreateWriteOffResult replay(WriteOff existing, String username, String hash) {
        if (!existing.getRequester().equals(username) || !existing.getRequestHash().equals(hash)) {
            failed("idempotency_key_reuse");
            throw new IdempotencyKeyReuseException();
        }
        return new CreateWriteOffResult(existing, true);
    }

    @Transactional
    public WriteOff approve(Long id, String username) {
        var locked = writeOffs.findForUpdate(id).orElseThrow(WriteOffService::writeOffNotFound);
        requireTransition(locked, WriteOffStatus.APPROVED);
        Long materialId = locked.getMaterial().getId();
        if (materials.debit(materialId, locked.getQuantity(), Instant.now()) == 0) {
            if (!materials.existsById(materialId)) { throw materialNotFound(); }
            failed("insufficient_balance");
            throw new InsufficientBalanceException();
        }
        var writeOff = writeOffs.findWithMaterialById(id).orElseThrow(WriteOffService::writeOffNotFound);
        writeOff.approve(username);
        appendEvent(writeOff, "WRITE_OFF_APPROVED", username);
        afterCommit(() -> {
            meters.counter("writeoffs.approved").increment();
            log.info("write_off_approved writeOffId={} materialId={} quantity={} approvedBy={}",
                    id, materialId, writeOff.getQuantity(), username);
        });
        return writeOff;
    }

    @Transactional
    public WriteOff complete(Long id, String username) {
        var writeOff = writeOffs.findForUpdate(id).orElseThrow(WriteOffService::writeOffNotFound);
        requireTransition(writeOff, WriteOffStatus.DONE);
        writeOff.complete();
        var material = writeOff.getMaterial();
        Hibernate.initialize(material);
        appendEvent(writeOff, "WRITE_OFF_COMPLETED", username);
        afterCommit(() -> {
            meters.counter("writeoffs.completed").increment();
            log.info("write_off_completed writeOffId={} materialId={} completedBy={}", id, material.getId(), username);
        });
        return writeOff;
    }

    @Transactional(readOnly = true)
    public WriteOff get(Long id, String username, boolean privileged) {
        return writeOffs.findWithMaterialById(id)
                .filter(writeOff -> privileged || writeOff.getRequester().equals(username))
                .orElseThrow(WriteOffService::writeOffNotFound);
    }

    @Transactional(readOnly = true)
    public Page<WriteOff> search(WriteOffStatus status, String requester, boolean privileged, Pageable pageable) {
        if (privileged) {
            return status == null ? writeOffs.findAllByOrderByCreatedAtDesc(pageable)
                    : writeOffs.findByStatusOrderByCreatedAtDesc(status, pageable);
        }
        return status == null ? writeOffs.findByRequesterOrderByCreatedAtDesc(requester, pageable)
                : writeOffs.findByRequesterAndStatusOrderByCreatedAtDesc(requester, status, pageable);
    }

    /**
     * Записывает событие outbox с данными заявки.
     */
    private void appendEvent(WriteOff writeOff, String eventType, String actor) {
        outbox.append("WriteOff", writeOff.getId(), eventType, Map.of(
                "writeOffId", writeOff.getId(), "materialId", writeOff.getMaterial().getId(),
                "quantity", writeOff.getQuantity(), "totalCost", writeOff.getTotalCost(),
                "status", writeOff.getStatus().name(), "actor", actor));
    }

    private void requireTransition(WriteOff writeOff, WriteOffStatus target) {
        if (!writeOff.getStatus().canTransitionTo(target)) {
            failed("invalid_status_transition");
            throw new InvalidStatusTransitionException(writeOff.getStatus(), target);
        }
    }

    private void failed(String reason) { meters.counter("writeoffs.failed", "reason", reason).increment(); }

    private static boolean isIdempotencyConflict(Throwable cause) {
        for (Throwable error = cause; error != null; error = error.getCause()) {
            if (error instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                return true;
            }
            if (error instanceof ConstraintViolationException violation
                    && IDEMPOTENCY_CONSTRAINT.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Вычисляет SHA-256 хеш нормализованных параметров запроса.
     */
    private static String requestHash(CreateWriteOffRequest command) {
        String normalized = command.materialId() + "|" + command.quantity().stripTrailingZeros().toPlainString();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 недоступен", ex);
        }
    }

    /**
     * Выполняет действие после успешного коммита транзакции.
     */
    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { action.run(); }
        });
    }

    private static ResourceNotFoundException materialNotFound() {
        return new ResourceNotFoundException("Материал не найден");
    }

    private static ResourceNotFoundException writeOffNotFound() {
        return new ResourceNotFoundException("Списание не найдено");
    }
}
