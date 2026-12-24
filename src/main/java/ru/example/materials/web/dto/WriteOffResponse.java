package ru.example.materials.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import ru.example.materials.domain.WriteOffStatus;

public record WriteOffResponse(Long id, Long materialId, String materialCode, BigDecimal quantity,
        BigDecimal unitPrice, BigDecimal totalCost, WriteOffStatus status, String requester,
        String approvedBy, Instant createdAt, Instant updatedAt) {}
