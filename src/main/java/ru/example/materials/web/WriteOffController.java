package ru.example.materials.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import ru.example.materials.domain.WriteOffStatus;
import ru.example.materials.service.WriteOffService;
import ru.example.materials.web.dto.CreateWriteOffRequest;
import ru.example.materials.web.dto.PageResponse;
import ru.example.materials.web.dto.WriteOffResponse;
import ru.example.materials.web.mapper.WriteOffMapper;

/**
 * REST API списаний: создание заявок, смена статусов, чтение и поиск.
 */
@RestController
@Validated
@RequestMapping("/api/v1/write-offs")
public class WriteOffController {
    private final WriteOffService writeOffs;

    public WriteOffController(WriteOffService writeOffs) { this.writeOffs = writeOffs; }

    @PostMapping
    @PreAuthorize("hasAnyRole('REQUESTER','APPROVER','ADMIN')")
    public ResponseEntity<WriteOffResponse> create(
            @RequestHeader("Idempotency-Key") @Size(min = 8, max = 128) @Pattern(regexp = "[A-Za-z0-9._:-]+") String key,
            @Valid @RequestBody CreateWriteOffRequest request, Authentication authentication) {
        var result = writeOffs.create(request, authentication.getName(), key);
        var response = WriteOffMapper.toResponse(result.writeOff());
        // Повтор с тем же ключом возвращает 200 и заголовок Idempotent-Replay: true,
        // новая заявка — 201 и Location.
        if (result.replayed()) { return ResponseEntity.ok().header("Idempotent-Replay", "true").body(response); }
        return ResponseEntity.created(URI.create("/api/v1/write-offs/" + response.id())).body(response);
    }

    // Ограничиваем номер и размер страницы, чтобы тяжёлый запрос с большим смещением
    // и слишком большой ответ не нагружали БД.
    @GetMapping
    public PageResponse<WriteOffResponse> list(@RequestParam(required = false) WriteOffStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, Authentication authentication) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
        return PageResponse.from(writeOffs.search(status, authentication.getName(), privileged(authentication), pageable)
                .map(WriteOffMapper::toResponse));
    }

    @GetMapping("/{id}")
    public WriteOffResponse get(@PathVariable Long id, Authentication authentication) {
        return WriteOffMapper.toResponse(writeOffs.get(id, authentication.getName(), privileged(authentication)));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('APPROVER','ADMIN')")
    public WriteOffResponse approve(@PathVariable Long id, Authentication authentication) {
        return WriteOffMapper.toResponse(writeOffs.approve(id, authentication.getName()));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('APPROVER','ADMIN')")
    public WriteOffResponse complete(@PathVariable Long id, Authentication authentication) {
        return WriteOffMapper.toResponse(writeOffs.complete(id, authentication.getName()));
    }

    /**
     * Возвращает {@code true} для ролей APPROVER и ADMIN.
     */
    private static boolean privileged(Authentication authentication) {
        return authentication.getAuthorities().stream().anyMatch(authority ->
                "ROLE_ADMIN".equals(authority.getAuthority()) || "ROLE_APPROVER".equals(authority.getAuthority()));
    }
}
