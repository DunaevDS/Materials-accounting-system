package ru.example.materials.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.example.materials.domain.Material;
import ru.example.materials.repository.MaterialRepository;
import ru.example.materials.service.exception.ResourceNotFoundException;
import ru.example.materials.web.dto.CreateMaterialRequest;

/**
 * Справочник материалов.
 */
@Service
public class MaterialService {
    private final MaterialRepository repository;

    public MaterialService(MaterialRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true)
    public Page<Material> findAll(Pageable pageable) { return repository.findAll(pageable); }

    @Transactional(readOnly = true)
    public Material get(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Материал не найден"));
    }

    @Transactional
    public Material create(CreateMaterialRequest request) {
        // Если код материала уже занят, срабатывает уникальное ограничение БД,
        // и обработчик ошибок возвращает 409 DATA_INTEGRITY_VIOLATION.
        return repository.save(new Material(request.code(), request.name(), request.unit(), request.balance(),
                request.unitPrice()));
    }
}
