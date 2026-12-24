package ru.example.materials.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import ru.example.materials.service.exception.InvalidStatusTransitionException;

/**
 * Заявка на списание материала.
 */
@Entity
// Уникальный индекс в БД не даёт создать две заявки с одним ключом,
// даже если два одинаковых запроса пришли одновременно.
@Table(name = "write_offs", uniqueConstraints = @UniqueConstraint(
        name = "uq_write_offs_idempotency_key", columnNames = "idempotency_key"))
public class WriteOff {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "id")
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "material_id", nullable = false)
    private Material material;
    @Column(name = "quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal quantity;
    // Цена и сумма фиксируются при создании заявки и потом не пересчитываются —
    // даже если цена материала изменится.
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;
    @Column(name = "total_cost", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalCost;
    @Enumerated(EnumType.STRING) @Column(name = "status", nullable = false, length = 16)
    private WriteOffStatus status;
    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;
    // Хеш параметров запроса нужен, чтобы отличить повтор того же запроса
    // от попытки прислать другое тело с тем же ключом идемпотентности.
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;
    @Column(name = "requester", nullable = false, length = 64)
    private String requester;
    @Column(name = "approved_by", length = 64)
    private String approvedBy;
    @Version @Column(name = "version", nullable = false)
    private Long version;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WriteOff() {}

    public WriteOff(Material material, BigDecimal quantity, BigDecimal unitPrice, BigDecimal totalCost,
                    String idempotencyKey, String requestHash, String requester) {
        this.material = material;
        // Приводим количество к 4 знакам после запятой под формат NUMERIC(19,4).
        // Больше 4 знаков отсекает валидация запроса, поэтому округление не требуется.
        this.quantity = quantity.setScale(4);
        this.unitPrice = unitPrice;
        this.totalCost = totalCost;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.requester = requester;
        this.status = WriteOffStatus.NEW;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = createdAt;
    }

    public void approve(String user) {
        transitionTo(WriteOffStatus.APPROVED);
        approvedBy = user;
    }

    public void complete() { transitionTo(WriteOffStatus.DONE); }

    /**
     * Меняет статус заявки на допустимый целевой статус.
     */
    private void transitionTo(WriteOffStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(status, target);
        }
        status = target;
        // Обрезаем время до микросекунд: с такой точностью его хранит PostgreSQL,
        // иначе значения в приложении и БД могут разойтись.
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() { return id; }
    public Material getMaterial() { return material; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getTotalCost() { return totalCost; }
    public WriteOffStatus getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public String getRequester() { return requester; }
    public String getApprovedBy() { return approvedBy; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
