package com.nexora.audit.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.domain.AuditEvent;
import com.nexora.audit.domain.AuditEventRepository;
import java.time.Clock;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records who did what. MANDATORY: the caller's transaction must exist, so the action and its audit row
 * commit together, and an action that fails leaves no audit row.
 */
@Service
public class AuditService {

    private final AuditEventRepository events;
    private final AuditActor actor;
    private final Clock clock;

    public AuditService(AuditEventRepository events, AuditActor actor, Clock clock) {
        this.events = events;
        this.actor = actor;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditAction action, long entityId, Map<String, Object> metadata) {
        events.save(new AuditEvent(actor.requireId(), action, entityId, metadata, clock.instant()));
    }
}
