package ru.example.materials.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record MaterialResponse(Long id, String code, String name, String unit, BigDecimal balance,
        BigDecimal unitPrice, Long version, Instant createdAt, Instant updatedAt) {}
