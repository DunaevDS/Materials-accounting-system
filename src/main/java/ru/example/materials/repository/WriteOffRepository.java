package ru.example.materials.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.example.materials.domain.WriteOff;
import ru.example.materials.domain.WriteOffStatus;

public interface WriteOffRepository extends JpaRepository<WriteOff, Long> {
    /**
     * Поиск заявки по ключу идемпотентности с загрузкой материала.
     */
    @EntityGraph(attributePaths = "material")
    Optional<WriteOff> findByIdempotencyKey(String key);

    /**
     * Блокирует строку заявки на время смены статуса.
     * Пессимистичная блокировка здесь проще и надёжнее оптимистичного retry:
     * параллельные approve/complete одной заявки сериализуются, второй получает 409.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WriteOff w where w.id = :id")
    Optional<WriteOff> findForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = "material")
    @Query("select w from WriteOff w where w.id = :id")
    Optional<WriteOff> findWithMaterialById(@Param("id") Long id);

    // @EntityGraph сразу загружает материал вместе с заявкой:
    // при сборке списка не выполняется отдельный запрос на каждую заявку.
    @EntityGraph(attributePaths = "material")
    Page<WriteOff> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = "material")
    Page<WriteOff> findByRequesterOrderByCreatedAtDesc(String requester, Pageable pageable);

    @EntityGraph(attributePaths = "material")
    Page<WriteOff> findByStatusOrderByCreatedAtDesc(WriteOffStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "material")
    Page<WriteOff> findByRequesterAndStatusOrderByCreatedAtDesc(String requester, WriteOffStatus status, Pageable pageable);
}
