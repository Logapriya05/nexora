package com.nexora.ingestion.api;

import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.PageResponse;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionStatus;
import com.nexora.ingestion.service.IngestionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Imports (uploaded files and network fetches) and their status. ADMIN only. */
@RestController
@RequestMapping("/api/v1/admin/ingestion-jobs")
public class IngestionController {

    public record IngestionJobDto(
            Long id, Long sourceId, String kind, String status, String fileName, String contentSha256,
            Instant startedAt, Instant completedAt, int recordsSeen, int recordsSucceeded, int recordsFailed,
            int recordsDuplicate, int listingsCreated, int observationsCreated, String failureReason,
            Long retryOfJobId, int attempt, boolean retryable) {
    }

    public record IngestionErrorDto(int rowNumber, String sourceRecordKey, String errorCode, String message,
                                    boolean retryable, int attemptCount) {
    }

    private final IngestionService ingestion;

    public IngestionController(IngestionService ingestion) {
        this.ingestion = ingestion;
    }

    public record FetchRequest(@NotNull @Min(1) Long sourceId) {
    }

    @Operation(summary = "Queue reading a source over the network; returns the PENDING job (202)",
            description = "409 if the source has no API, is paused, or is already being fetched")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<IngestionJobDto> fetch(@Valid @RequestBody FetchRequest request) {
        return respond(ingestion.queueFetch(request.sourceId()));
    }

    @Operation(summary = "Import a CSV", description = "Returns the finished job (201), including partial failures. "
            + "With async=true returns the PENDING job (202) and a background worker imports the file")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IngestionJobDto> importCsv(@RequestParam @Min(1) long sourceId,
                                                     @RequestParam(defaultValue = "false") boolean async,
                                                     @RequestPart("file") MultipartFile file) throws IOException {
        return respond(ingestion.importCsv(sourceId, checkedName(file), file.getBytes(), async));
    }

    @Operation(summary = "Run a retryable job again as a new job; 409 if a retry cannot help",
            description = "A file job is finished on return (201) unless async=true; a fetch is always queued (202)")
    @PostMapping("/{jobId}/retry")
    public ResponseEntity<IngestionJobDto> retry(@PathVariable @Min(1) long jobId,
                                                 @RequestParam(defaultValue = "false") boolean async) {
        return respond(ingestion.retry(jobId, async));
    }

    @Operation(summary = "Take a waiting job out of the queue; 409 once it has started")
    @PostMapping("/{jobId}/cancel")
    public IngestionJobDto cancel(@PathVariable @Min(1) long jobId) {
        return toDto(ingestion.cancel(jobId));
    }

    /** Files that cannot be a CSV are refused before a job exists. What is inside is checked by the import. */
    static String checkedName(MultipartFile file) {
        if (file.isEmpty()) {
            throw new InvalidRequestException("file is empty");
        }
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()
                ? "upload.csv" : file.getOriginalFilename();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new InvalidRequestException("only .csv files are accepted");
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static ResponseEntity<IngestionJobDto> respond(IngestionJob job) {
        HttpStatus status = job.getStatus() == IngestionStatus.PENDING ? HttpStatus.ACCEPTED : HttpStatus.CREATED;
        return ResponseEntity.status(status).location(URI.create("/api/v1/admin/ingestion-jobs/" + job.getId())).body(toDto(job));
    }

    @GetMapping
    public PageResponse<IngestionJobDto> list(@RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                              @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return PageResponse.from(ingestion.listJobs(page, size), IngestionController::toDto);
    }

    @GetMapping("/{jobId}")
    public IngestionJobDto get(@PathVariable @Min(1) long jobId) {
        return toDto(ingestion.getJob(jobId));
    }

    @GetMapping("/{jobId}/errors")
    public PageResponse<IngestionErrorDto> errors(@PathVariable @Min(1) long jobId,
                                                  @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                                  @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return PageResponse.from(ingestion.listErrors(jobId, page, size), IngestionController::toDto);
    }

    static IngestionJobDto toDto(IngestionJob j) {
        return new IngestionJobDto(j.getId(), j.getSourceId(), j.getKind().name(), j.getStatus().name(), j.getFileName(),
                j.getContentSha256(), j.getStartedAt(), j.getCompletedAt(), j.getRecordsSeen(),
                j.getRecordsSucceeded(), j.getRecordsFailed(), j.getRecordsDuplicate(), j.getListingsCreated(),
                j.getObservationsCreated(), j.getFailureReason(),
                j.getRetryOfJobId(), j.getAttempt(), j.isRetryable());
    }

    static IngestionErrorDto toDto(IngestionError e) {
        return new IngestionErrorDto(e.getRowNumber(), e.getSourceRecordKey(), e.getErrorCode(), e.getMessage(),
                e.isRetryable(), e.getAttemptCount());
    }
}
