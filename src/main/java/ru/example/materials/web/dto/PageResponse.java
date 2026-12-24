package ru.example.materials.web.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Ответ с постраничным списком элементов.
 * Собственный DTO вместо сериализации {@link Page}: JSON-структура {@code PageImpl} нестабильна
 * и зависит от внутренностей Spring Data.
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
