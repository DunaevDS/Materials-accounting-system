package ru.example.materials.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import ru.example.materials.domain.Material;
import ru.example.materials.domain.WriteOff;
import ru.example.materials.domain.WriteOffStatus;
import ru.example.materials.web.dto.MaterialResponse;
import ru.example.materials.web.dto.WriteOffResponse;
import ru.example.materials.web.mapper.MaterialMapper;
import ru.example.materials.web.mapper.WriteOffMapper;

@DisplayName("Мапперы доменных сущностей в DTO")
class MapperTest {

    private static Material material() {
        Material material = new Material("MAT-001", "Сталь листовая", "кг",
                new BigDecimal("1000.0000"), new BigDecimal("120.5000"));
        ReflectionTestUtils.setField(material, "id", 42L);
        ReflectionTestUtils.setField(material, "version", 3L);
        return material;
    }

    @Test
    @DisplayName("MaterialMapper переносит все поля без искажения scale")
    void materialMapperMapsAllFields() {
        Material material = material();

        MaterialResponse response = MaterialMapper.toResponse(material);

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.code()).isEqualTo("MAT-001");
        assertThat(response.name()).isEqualTo("Сталь листовая");
        assertThat(response.unit()).isEqualTo("кг");
        assertThat(response.balance().toPlainString()).isEqualTo("1000.0000");
        assertThat(response.balance().scale()).isEqualTo(4);
        assertThat(response.unitPrice().toPlainString()).isEqualTo("120.5000");
        assertThat(response.unitPrice().scale()).isEqualTo(4);
        assertThat(response.version()).isEqualTo(3L);
        assertThat(response.createdAt()).isNotNull().isEqualTo(response.updatedAt());
    }

    @Test
    @DisplayName("MaterialMapper не меняет значение, если BigDecimal пришёл с меньшим scale")
    void materialMapperKeepsValueForNotScaledInput() {
        Material material = new Material("MAT-009", "Песок", "т",
                new BigDecimal("1.5"), new BigDecimal("0.25"));
        ReflectionTestUtils.setField(material, "id", 7L);

        MaterialResponse response = MaterialMapper.toResponse(material);

        assertThat(response.balance()).isEqualByComparingTo("1.5000");
        assertThat(response.balance().scale()).isEqualTo(4);
        assertThat(response.unitPrice()).isEqualByComparingTo("0.2500");
        assertThat(response.unitPrice().scale()).isEqualTo(4);
    }

    @Test
    @DisplayName("WriteOffMapper переносит поля списания, материала и не искажает totalCost")
    void writeOffMapperMapsAllFields() {
        Material material = material();
        WriteOff writeOff = new WriteOff(material, new BigDecimal("2.5"), material.getUnitPrice(),
                new BigDecimal("301.2500"), "idem-key-0001", "hash", "requester");
        ReflectionTestUtils.setField(writeOff, "id", 55L);

        WriteOffResponse response = WriteOffMapper.toResponse(writeOff);

        assertThat(response.id()).isEqualTo(55L);
        assertThat(response.materialId()).isEqualTo(42L);
        assertThat(response.materialCode()).isEqualTo("MAT-001");
        assertThat(response.quantity().toPlainString()).isEqualTo("2.5000");
        assertThat(response.quantity().scale()).isEqualTo(4);
        assertThat(response.unitPrice().toPlainString()).isEqualTo("120.5000");
        assertThat(response.totalCost().toPlainString()).isEqualTo("301.2500");
        assertThat(response.status()).isEqualTo(WriteOffStatus.NEW);
        assertThat(response.requester()).isEqualTo("requester");
        assertThat(response.approvedBy()).isNull();
        assertThat(response.createdAt()).isNotNull().isEqualTo(response.updatedAt());
    }

    @Test
    @DisplayName("WriteOffMapper отражает approvedBy после согласования")
    void writeOffMapperShowsApprovedBy() {
        Material material = material();
        WriteOff writeOff = new WriteOff(material, new BigDecimal("10"), material.getUnitPrice(),
                new BigDecimal("1205.0000"), "idem-key-0002", "hash", "requester");
        writeOff.approve("approver");

        WriteOffResponse response = WriteOffMapper.toResponse(writeOff);

        assertThat(response.status()).isEqualTo(WriteOffStatus.APPROVED);
        assertThat(response.approvedBy()).isEqualTo("approver");
        assertThat(response.totalCost().toPlainString()).isEqualTo("1205.0000");
    }
}
