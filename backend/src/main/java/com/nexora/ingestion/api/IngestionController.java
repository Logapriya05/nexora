package com.nexora.ingestion.api;

import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.PageResponse;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.service.IngestionService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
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

/** CSV imports and their status. Unauthenticated until Phase 2 (see known limitations). */
@RestController
@RequestMapping("/api/v1/admin/ingestion-jobs")
public class IngestionController {

    public record IngestionJobDto(
            Long id, Long sourceId, String status, String fileName, String contentSha256,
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

    /** Imports a CSV synchronously and returns the finished job (201), including partial failures. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IngestionJobDto> importCsv(@RequestParam @Min(1) long sourceId,
                                                     @RequestPart("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new InvalidRequestException("file is empty");
        }
        String name = file.getOriginalFilename() == null ? "upload.csv" : file.getOriginalFilename();
        String fileName = name.length() > 255 ? name.substring(name.length() - 255) : name;
        IngestionJob job = ingestion.importCsv(sourceId, fileName, file.getBytes());
        return ResponseEntity.created(URI.create("/api/v1/admin/ingestion-jobs/" + job.getId())).body(toDto(job));
    }

    /** Runs the stored file of a retryable job again; returns the new job (201). 409 if there is nothing to retry. */
    @PostMapping("/{jobId}/retry")
    public ResponseEntity<IngestionJobDto> retry(@PathVariable @Min(1) long jobId) {
        IngestionJob job = ingestion.retry(jobId);
        return ResponseEntity.created(URI.create("/api/v1/admin/ingestion-jobs/" + job.getId())).body(toDto(job));
    }

    @GetMapping
    public PageResponse<IngestionJobDto> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                              @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return PageResponse.from(ingestion.listJobs(page, size), IngestionController::toDto);
    }

    @GetMapping("/{jobId}")
    public IngestionJobDto get(@PathVariable @Min(1) long jobId) {
        return toDto(ingestion.getJob(jobId));
    }

    @GetMapping("/{jobId}/errors")
    public PageResponse<IngestionErrorDto> errors(@PathVariable @Min(1) long jobId,
                                                  @RequestParam(defaultValue = "0") @Min(0) int page,
                                                  @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return PageResponse.from(ingestion.listErrors(jobId, page, size), IngestionController::toDto);
    }

    static IngestionJobDto toDto(IngestionJob j) {
        return new IngestionJobDto(j.getId(), j.getSourceId(), j.getStatus().name(), j.getFileName(),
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
