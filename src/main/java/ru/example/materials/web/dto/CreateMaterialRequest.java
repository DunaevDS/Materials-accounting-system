package ru.example.materials.web.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/**
 * Тело создания материала.
 */
public record CreateMaterialRequest(
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 16) String unit,
        @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 4) BigDecimal balance,
        @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 4) BigDecimal unitPrice) {}
