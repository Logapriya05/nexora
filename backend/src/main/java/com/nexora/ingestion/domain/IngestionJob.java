package com.nexora.ingestion.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One import run. Counts: seen = succeeded + failed. "duplicate" rows are a subset of
 * succeeded: rows whose observation was already stored, so re-running a file is visibly a no-op.
 */
@Entity
@Table(name = "ingestion_jobs")
public class IngestionJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IngestionStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "content_sha256", length = 64, columnDefinition = "bpchar(64)")
    private String contentSha256;

    @Column(name = "records_seen", nullable = false)
    private int recordsSeen;

    @Column(name = "records_succeeded", nullable = false)
    private int recordsSucceeded;

    @Column(name = "records_failed", nullable = false)
    private int recordsFailed;

    @Column(name = "records_duplicate", nullable = false)
    private int recordsDuplicate;

    @Column(name = "listings_created", nullable = false)
    private int listingsCreated;

    @Column(name = "observations_created", nullable = false)
    private int observationsCreated;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    /** The job this one repeats, if any. */
    @Column(name = "retry_of_job_id")
    private Long retryOfJobId;

    @Column(nullable = false)
    private int attempt = 1;

    /** True while the stored file can be run again and that could help. */
    @Column(nullable = false)
    private boolean retryable;

    protected IngestionJob() {
    }

    public IngestionJob(Long sourceId, String fileName, String contentSha256, Instant startedAt) {
        this.sourceId = sourceId;
        this.fileName = fileName;
        this.contentSha256 = contentSha256;
        this.startedAt = startedAt;
        this.status = IngestionStatus.RUNNING;
    }

    /** The next attempt with the same file. This job gives up its own retry. */
    public IngestionJob retry(Instant now) {
        IngestionJob next = new IngestionJob(sourceId, fileName, contentSha256, now);
        next.retryOfJobId = id;
        next.attempt = attempt + 1;
        this.retryable = false;
        return next;
    }

    public void allowRetry() {
        this.retryable = true;
    }

    public void finish(JobCounters c, Instant now) {
        this.recordsSeen = c.seen();
        this.recordsSucceeded = c.succeeded();
        this.recordsFailed = c.failed();
        this.recordsDuplicate = c.duplicate();
        this.listingsCreated = c.listingsCreated();
        this.observationsCreated = c.observationsCreated();
        this.completedAt = now;
        if (c.failed() == 0) {
            this.status = IngestionStatus.COMPLETED;
        } else if (c.succeeded() > 0) {
            this.status = IngestionStatus.PARTIALLY_FAILED;
        } else {
            this.status = IngestionStatus.FAILED;
            this.failureReason = "Every record failed validation or could not be saved";
        }
    }

    public void fail(String reason, Instant now) {
        this.status = IngestionStatus.FAILED;
        this.failureReason = reason.length() > 500 ? reason.substring(0, 497) + "..." : reason;
        this.completedAt = now;
    }

    public Long getId() { return id; }
    public Long getSourceId() { return sourceId; }
    public IngestionStatus getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getFileName() { return fileName; }
    public String getContentSha256() { return contentSha256; }
    public int getRecordsSeen() { return recordsSeen; }
    public int getRecordsSucceeded() { return recordsSucceeded; }
    public int getRecordsFailed() { return recordsFailed; }
    public int getRecordsDuplicate() { return recordsDuplicate; }
    public int getListingsCreated() { return listingsCreated; }
    public int getObservationsCreated() { return observationsCreated; }
    public String getFailureReason() { return failureReason; }
    public Long getRetryOfJobId() { return retryOfJobId; }
    public int getAttempt() { return attempt; }
    public boolean isRetryable() { return retryable; }
}
