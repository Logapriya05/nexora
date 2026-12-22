package com.nexora.source.api;

import com.nexora.source.domain.Source;
import com.nexora.source.domain.SourceType;
import com.nexora.source.service.SourceService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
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

    /** userId null takes the source away from its partner. */
    public record ChangeOwnerRequest(@Min(1) Long userId) {
    }

    private final SourceService sources;

    public SourceController(SourceService sources) {
        this.sources = sources;
    }

    @GetMapping("/sources")
    public List<SourceDto> sources() {
        return sources.sources().stream().map(SourceController::toDto).toList();
    }

    @GetMapping("/stores")
    public List<StoreDto> stores() {
        return sources.stores().stream()
                .map(s -> new StoreDto(s.getId(), s.getName(), s.getRegion(), s.getSource().getId(),
                        s.getSource().getName(), s.getSource().isSynthetic()))
                .toList();
    }

    /** Registers a source that CSV files can then be imported into. */
    @PostMapping("/admin/sources")
    @ResponseStatus(HttpStatus.CREATED)
    public SourceDto createSource(@Valid @RequestBody CreateSourceRequest request) {
        return toDto(sources.create(request.name(), request.sourceType(), request.termsReference()));
    }

    /** Pause (imports and retries get 409) or resume. */
    @PatchMapping("/admin/sources/{sourceId}")
    public SourceDto updateSource(@PathVariable @Min(1) Long sourceId, @Valid @RequestBody UpdateSourceRequest request) {
        return toDto(sources.setPaused(sourceId, request.status() == RequestedStatus.PAUSED));
    }

    @Operation(summary = "Give a source to a partner, who can then upload feeds into it",
            description = "409 if the user does not have the PARTNER role or the source is read over the network")
    @PutMapping("/admin/sources/{sourceId}/owner")
    public SourceDto changeOwner(@PathVariable @Min(1) Long sourceId, @Valid @RequestBody ChangeOwnerRequest request) {
        return toDto(sources.changeOwner(sourceId, request.userId()));
    }

    private static SourceDto toDto(Source s) {
        return new SourceDto(s.getId(), s.getName(), s.getSourceType().name(), s.getStatus(), s.isSynthetic(),
                s.getTermsReference(), s.getFetcher() != null);
    }
}
