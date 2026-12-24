package ru.example.materials.web.mapper;

import ru.example.materials.domain.Material;
import ru.example.materials.web.dto.MaterialResponse;

public final class MaterialMapper {
    private MaterialMapper() {}

    public static MaterialResponse toResponse(Material material) {
        return new MaterialResponse(material.getId(), material.getCode(), material.getName(), material.getUnit(),
                material.getBalance(), material.getUnitPrice(), material.getVersion(), material.getCreatedAt(),
                material.getUpdatedAt());
    }
}
