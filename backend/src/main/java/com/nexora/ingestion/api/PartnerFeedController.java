package com.nexora.ingestion.api;

import com.nexora.common.api.PageResponse;
import com.nexora.ingestion.api.IngestionController.IngestionErrorDto;
import com.nexora.ingestion.api.IngestionController.IngestionJobDto;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.service.PartnerFeedService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Partner feeds", description = "CSV feeds of the logged-in partner, for the sources an administrator gave them")
@RestController
@RequestMapping("/api/v1/partner")
public class PartnerFeedController {

    public record PartnerSourceDto(Long id, String name, String status, boolean synthetic) {
    }

    private final PartnerFeedService feeds;

    public PartnerFeedController(PartnerFeedService feeds) {
        this.feeds = feeds;
    }

    @GetMapping("/sources")
    public List<PartnerSourceDto> sources() {
        return feeds.ownSources().stream()
                .map(s -> new PartnerSourceDto(s.getId(), s.getName(), s.getStatus(), s.isSynthetic())).toList();
    }

    @Operation(summary = "Submit a CSV feed; returns the PENDING job (202)", description = "Same columns as an admin import")
    @PostMapping(path = "/feeds", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IngestionJobDto> submit(@RequestParam @Min(1) long sourceId,
                                                  @RequestPart("file") MultipartFile file) throws IOException {
        IngestionJob job = feeds.submit(sourceId, IngestionController.checkedName(file), file.getBytes());
        return ResponseEntity.accepted().location(URI.create("/api/v1/partner/feeds/" + job.getId()))
                .body(IngestionController.toDto(job));
    }

    @GetMapping("/feeds")
    public PageResponse<IngestionJobDto> list(@RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                              @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return PageResponse.from(feeds.ownJobs(page, size), IngestionController::toDto);
    }

    @GetMapping("/feeds/{jobId}")
    public IngestionJobDto get(@PathVariable @Min(1) long jobId) {
        return IngestionController.toDto(feeds.ownJob(jobId));
    }

    @GetMapping("/feeds/{jobId}/errors")
    public PageResponse<IngestionErrorDto> errors(@PathVariable @Min(1) long jobId,
                                                  @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                                  @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return PageResponse.from(feeds.ownErrors(jobId, page, size), IngestionController::toDto);
    }
}
