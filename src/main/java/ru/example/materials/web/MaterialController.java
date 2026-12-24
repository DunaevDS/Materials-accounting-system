package ru.example.materials.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import ru.example.materials.service.MaterialService;
import ru.example.materials.web.dto.CreateMaterialRequest;
import ru.example.materials.web.dto.MaterialResponse;
import ru.example.materials.web.dto.PageResponse;
import ru.example.materials.web.mapper.MaterialMapper;

/**
 * REST API справочника материалов.
 */
@RestController
@RequestMapping("/api/v1/materials")
@Validated
public class MaterialController {
    private final MaterialService materials;

    public MaterialController(MaterialService materials) { this.materials = materials; }

    @GetMapping
    public PageResponse<MaterialResponse> list(@RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
                                               @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(materials.findAll(PageRequest.of(page, size, Sort.by("id")))
                .map(MaterialMapper::toResponse));
    }

    @GetMapping("/{id}")
    public MaterialResponse get(@PathVariable Long id) {
        return MaterialMapper.toResponse(materials.get(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MaterialResponse> create(@Valid @RequestBody CreateMaterialRequest request) {
        var response = MaterialMapper.toResponse(materials.create(request));
        return ResponseEntity.created(URI.create("/api/v1/materials/" + response.id())).body(response);
    }
}
