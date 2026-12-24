package ru.example.materials.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Материал и его остаток на складе.
 */
@Entity
@Table(name = "materials")
public class Material {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "id")
    private Long id;
    @Column(name = "code", nullable = false, length = 64)
    private String code;
    @Column(name = "name", nullable = false, length = 255)
    private String name;
    @Column(name = "unit", nullable = false, length = 16)
    private String unit;
    @Column(name = "balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;
    @Version @Column(name = "version", nullable = false)
    private Long version;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Material() {}

    public Material(String code, String name, String unit, BigDecimal balance, BigDecimal unitPrice) {
        this.code = code;
        this.name = name;
        this.unit = unit;
        this.balance = balance.setScale(4);
        this.unitPrice = unitPrice.setScale(4);
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = createdAt;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public BigDecimal getBalance() { return balance; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
