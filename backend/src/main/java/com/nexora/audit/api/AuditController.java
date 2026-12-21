package com.nexora.audit.api;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.domain.AuditEvent;
import com.nexora.audit.domain.AuditEventRepository;
import com.nexora.common.api.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Audit", description = "Administrative actions, newest first (ADMIN only, read-only)")
@RestController
@RequestMapping("/api/v1/admin/audit-events")
public class AuditController {

    public record AuditEventDto(Long id, Instant createdAt, Long actorId, String actorEmail, String action,
                                String entityType, Long entityId, Map<String, Object> metadata) {
        static AuditEventDto from(AuditEvent e) {
            return new AuditEventDto(e.getId(), e.getCreatedAt(), e.getActor().getId(), e.getActor().getEmail(),
                    e.getAction().name(), e.getEntityType().name(), e.getEntityId(), e.getMetadata());
        }
    }

    private final AuditEventRepository events;

    public AuditController(AuditEventRepository events) {
        this.events = events;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<AuditEventDto> list(@RequestParam(required = false) AuditAction action,
                                            @RequestParam(required = false) AuditAction.EntityType entityType,
                                            @RequestParam(required = false) @Min(1) Long entityId,
                                            @RequestParam(defaultValue = "0") @Min(0) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Specification<AuditEvent> spec = Specification.allOf(
                equal("action", action), equal("entityType", entityType), equal("entityId", entityId));
        return PageResponse.from(events.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"))),
                AuditEventDto::from);
    }

    private static Specification<AuditEvent> equal(String field, Object value) {
        return (root, query, cb) -> value == null ? null : cb.equal(root.get(field), value);
    }
}
