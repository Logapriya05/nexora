package com.nexora.audit.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.domain.AuditEvent;
import com.nexora.audit.domain.AuditEventRepository;
import com.nexora.common.api.PageResponse;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads what {@link AuditService} recorded. */
@Service
public class AuditTrail {

    public record AuditEventDto(Long id, Instant createdAt, Long actorId, String actorEmail, String action,
                                String entityType, Long entityId, Map<String, Object> metadata) {
        static AuditEventDto from(AuditEvent e, String actorEmail) {
            return new AuditEventDto(e.getId(), e.getCreatedAt(), e.getActorId(), actorEmail,
                    e.getAction().name(), e.getEntityType().name(), e.getEntityId(), e.getMetadata());
        }
    }

    private final AuditEventRepository events;
    private final AuditActor actors;

    public AuditTrail(AuditEventRepository events, AuditActor actors) {
        this.events = events;
        this.actors = actors;
    }

    /** Newest first. Null filters are ignored. */
    @Transactional(readOnly = true)
    public PageResponse<AuditEventDto> list(AuditAction action, AuditAction.EntityType entityType, Long entityId,
                                            int page, int size) {
        Specification<AuditEvent> spec = Specification.allOf(
                equal("action", action), equal("entityType", entityType), equal("entityId", entityId));
        Page<AuditEvent> result = events.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
        Map<Long, String> emails = actors.emails(result.map(AuditEvent::getActorId).toSet()); // one query for the page
        return PageResponse.from(result, e -> AuditEventDto.from(e, emails.get(e.getActorId())));
    }

    private static Specification<AuditEvent> equal(String field, Object value) {
        return (root, query, cb) -> value == null ? null : cb.equal(root.get(field), value);
    }
}
