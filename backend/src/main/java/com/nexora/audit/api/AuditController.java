package com.nexora.audit.api;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditTrail;
import com.nexora.audit.service.AuditTrail.AuditEventDto;
import com.nexora.common.api.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Audit", description = "Administrative actions, newest first (ADMIN only, read-only)")
@RestController
@RequestMapping("/api/v1/admin/audit-events")
public class AuditController {

    private final AuditTrail trail;

    public AuditController(AuditTrail trail) {
        this.trail = trail;
    }

    @GetMapping
    public PageResponse<AuditEventDto> list(@RequestParam(required = false) AuditAction action,
                                            @RequestParam(required = false) AuditAction.EntityType entityType,
                                            @RequestParam(required = false) @Min(1) Long entityId,
                                            @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return trail.list(action, entityType, entityId, page, size);
    }
}
