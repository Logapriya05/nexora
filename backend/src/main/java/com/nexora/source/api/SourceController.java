package com.nexora.source.api;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.common.api.ConflictException;
import com.nexora.source.domain.Source;
import com.nexora.source.domain.SourceRepository;
import com.nexora.source.domain.SourceType;
import com.nexora.source.domain.StoreRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sources (where data comes from) and stores (sellers). Small reference data, so no paging. */
@RestController
@RequestMapping("/api/v1")
public class SourceController {

    public record SourceDto(Long id, String name, String sourceType, String status, boolean synthetic,
                            String termsReference) {
    }

    public record StoreDto(Long id, String name, String region, Long sourceId, String sourceName,
                           boolean synthetic) {
    }

    public record CreateSourceRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull SourceType sourceType,
            @Size(max = 500) String termsReference) {
    }

    private final SourceRepository sources;
    private final StoreRepository stores;
    private final AuditService audit;

    public SourceController(SourceRepository sources, StoreRepository stores, AuditService audit) {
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

    private static SourceDto toDto(Source s) {
        return new SourceDto(s.getId(), s.getName(), s.getSourceType().name(), s.getStatus(), s.isSynthetic(),
                s.getTermsReference());
    }
}
