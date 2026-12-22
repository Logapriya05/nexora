package com.nexora.source.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.domain.Role;
import com.nexora.identity.domain.UserAccount;
import com.nexora.identity.domain.UserAccountRepository;
import com.nexora.source.domain.Source;
import com.nexora.source.domain.SourceRepository;
import com.nexora.source.domain.SourceType;
import com.nexora.source.domain.Store;
import com.nexora.source.domain.StoreRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registers sources, pauses and resumes them, and gives them to partners. Every change is audited. */
@Service
public class SourceService {

    private final SourceRepository sources;
    private final StoreRepository stores;
    private final UserAccountRepository users;
    private final AuditService audit;

    public SourceService(SourceRepository sources, StoreRepository stores, UserAccountRepository users,
                         AuditService audit) {
        this.sources = sources;
        this.stores = stores;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Source> sources() {
        return sources.findAllByOrderByNameAsc();
    }

    /** With their sources loaded. */
    @Transactional(readOnly = true)
    public List<Store> stores() {
        return stores.findAllWithSource();
    }

    @Transactional
    public Source create(String requestedName, SourceType type, String termsReference) {
        String name = requestedName.trim();
        if (sources.findByNameIgnoreCase(name).isPresent()) {
            throw new ConflictException("A source named '" + name + "' already exists");
        }
        Source source = sources.save(new Source(name, type, termsReference));
        audit.record(AuditAction.SOURCE_CREATED, source.getId(), Map.of("name", name, "sourceType", type.name()));
        return source;
    }

    /** DISABLED sources stay disabled. Repeating the same status changes nothing. */
    @Transactional
    public Source setPaused(Long sourceId, boolean paused) {
        Source source = require(sourceId);
        if ("DISABLED".equals(source.getStatus())) {
            throw new ConflictException("Source " + sourceId + " is DISABLED and cannot be paused or resumed");
        }
        if (source.isActive() == paused) {
            if (paused) {
                source.pause();
            } else {
                source.resume();
            }
            audit.record(paused ? AuditAction.SOURCE_PAUSED : AuditAction.SOURCE_RESUMED, sourceId,
                    Map.of("name", source.getName()));
        }
        return source;
    }

    /** @param userId null takes the source away from its partner */
    @Transactional
    public Source changeOwner(Long sourceId, Long userId) {
        Source source = require(sourceId);
        if (userId != null) {
            UserAccount partner = users.findWithRolesById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
            if (!partner.getRoles().contains(Role.PARTNER)) {
                throw new ConflictException(partner.getEmail() + " does not have the PARTNER role");
            }
            if (source.getFetcher() != null) {
                throw new ConflictException("Source " + sourceId + " is read over the network and takes no feeds");
            }
        }
        if (!Objects.equals(source.getOwnerId(), userId)) {
            source.changeOwner(userId);
            audit.record(AuditAction.SOURCE_OWNER_CHANGED, sourceId,
                    Map.of("name", source.getName(), "owner", userId == null ? "none" : userId));
        }
        return source;
    }

    private Source require(Long sourceId) {
        return sources.findById(sourceId).orElseThrow(() -> new ResourceNotFoundException("Source", sourceId));
    }
}
