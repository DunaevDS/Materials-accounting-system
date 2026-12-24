package ru.example.materials.repository;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.example.materials.domain.Material;

public interface MaterialRepository extends JpaRepository<Material, Long> {
    /**
     * Атомарно списывает остаток материала.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Material m set m.balance = m.balance - :quantity, m.version = m.version + 1, m.updatedAt = :now where m.id = :id and m.balance >= :quantity")
    int debit(@Param("id") Long id, @Param("quantity") BigDecimal quantity, @Param("now") Instant now);

    boolean existsByCode(String code);
}
