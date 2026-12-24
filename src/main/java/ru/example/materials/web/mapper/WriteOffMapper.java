package ru.example.materials.web.mapper;

import ru.example.materials.domain.WriteOff;
import ru.example.materials.web.dto.WriteOffResponse;

public final class WriteOffMapper {
    private WriteOffMapper() {}

    public static WriteOffResponse toResponse(WriteOff writeOff) {
        var material = writeOff.getMaterial();
        return new WriteOffResponse(writeOff.getId(), material.getId(), material.getCode(), writeOff.getQuantity(),
                writeOff.getUnitPrice(), writeOff.getTotalCost(), writeOff.getStatus(), writeOff.getRequester(),
                writeOff.getApprovedBy(), writeOff.getCreatedAt(), writeOff.getUpdatedAt());
    }
}
