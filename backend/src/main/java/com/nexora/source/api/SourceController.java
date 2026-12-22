package com.nexora.source.api;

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
import com.nexora.source.domain.StoreRepository;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sources (where data comes from; fetchable ones are read over the network) and stores (sellers). Small reference data, so no paging. */
@RestController
@RequestMapping("/api/v1")
public class SourceController {

    public record SourceDto(Long id, String name, String sourceType, String status, boolean synthetic,
                            String termsReference, boolean fetchable) {
    }

    public record StoreDto(Long id, String name, String region, Long sourceId, String sourceName,
                           boolean synthetic) {
    }

    public record CreateSourceRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull SourceType sourceType,
            @Size(max = 500) String termsReference) {
    }

    public enum RequestedStatus { ACTIVE, PAUSED }

    public record UpdateSourceRequest(@NotNull RequestedStatus status) {
    }

    private final SourceRepository sources;
    private final StoreRepository stores;
    private final UserAccountRepository users;
    private final AuditService audit;

    public SourceController(SourceRepository sources, StoreRepository stores, UserAccountRepository users,
                            AuditService audit) {
        this.users = users;
        this.audit = audit;
        this.sources = sources;
        this.stores = stores;
    }

    @GetMapping("/sources")
    @Transactional(readOnly = true)
    public List<SourceDto> sources() {
        return sources.findAllByOrderByNameAsc().stream().map(SourceController::toDto).toList();
    }

    @GetMapping("/stores")
    @Transactional(readOnly = true)
    public List<StoreDto> stores() {
        return stores.findAllWithSource().stream()
                .map(s -> new StoreDto(s.getId(), s.getName(), s.getRegion(), s.getSource().getId(),
                        s.getSource().getName(), s.getSource().isSynthetic()))
                .toList();
    }

    /** Registers a source that CSV files can then be imported into. */
    @PostMapping("/admin/sources")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public SourceDto createSource(@Valid @RequestBody CreateSourceRequest request) {
        String name = request.name().trim();
        if (sources.findByNameIgnoreCase(name).isPresent()) {
            throw new ConflictException("A source named '" + name + "' already exists");
        }
        Source source = sources.save(new Source(name, request.sourceType(), request.termsReference()));
        audit.record(AuditAction.SOURCE_CREATED, source.getId(),
                Map.of("name", name, "sourceType", request.sourceType().name()));
        return toDto(source);
    }

    /** Pause (imports and retries get 409) or resume. DISABLED sources stay disabled. Repeating the same status changes nothing. */
    @PatchMapping("/admin/sources/{sourceId}")
    @Transactional
    public SourceDto updateSource(@PathVariable @Min(1) Long sourceId, @Valid @RequestBody UpdateSourceRequest request) {
        Source source = sources.findById(sourceId).orElseThrow(() -> new ResourceNotFoundException("Source", sourceId));
        if ("DISABLED".equals(source.getStatus())) {
            throw new ConflictException("Source " + sourceId + " is DISABLED and cannot be paused or resumed");
        }
        if (!source.getStatus().equals(request.status().name())) {
            boolean pause = request.status() == RequestedStatus.PAUSED;
            if (pause) {
                source.pause();
            } else {
                source.resume();
            }
            audit.record(pause ? AuditAction.SOURCE_PAUSED : AuditAction.SOURCE_RESUMED, sourceId,
                    Map.of("name", source.getName()));
        }
        return toDto(source);
    }

    /** userId null takes the source away from its partner. */
    public record ChangeOwnerRequest(@Min(1) Long userId) {
    }

    @Operation(summary = "Give a source to a partner, who can then upload feeds into it",
            description = "409 if the user does not have the PARTNER role or the source is read over the network")
    @PutMapping("/admin/sources/{sourceId}/owner")
    @Transactional
    public SourceDto changeOwner(@PathVariable @Min(1) Long sourceId, @Valid @RequestBody ChangeOwnerRequest request) {
        Source source = sources.findById(sourceId).orElseThrow(() -> new ResourceNotFoundException("Source", sourceId));
        Long userId = request.userId();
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
        return toDto(source);
    }

    private static SourceDto toDto(Source s) {
        return new SourceDto(s.getId(), s.getName(), s.getSourceType().name(), s.getStatus(), s.isSynthetic(),
                s.getTermsReference(), s.getFetcher() != null);
    }
}
