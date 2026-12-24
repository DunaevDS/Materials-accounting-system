package ru.example.materials.web.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/**
 * Тело создания списания.
 */
public record CreateWriteOffRequest(
        @NotNull @Positive Long materialId,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 15, fraction = 4) BigDecimal quantity) {}
