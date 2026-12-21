package com.nexora.ingestion.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A rejected source record: where it was, why, and whether retrying the same data could succeed. */
@Entity
@Table(name = "ingestion_errors")
public class IngestionError {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "source_record_key")
    private String sourceRecordKey;

    @Column(name = "error_code", nullable = false)
    private String errorCode;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(nullable = false)
    private boolean retryable;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    protected IngestionError() {
    }

    public IngestionError(Long jobId, int rowNumber, String sourceRecordKey, String errorCode, String message,
                          boolean retryable, int attemptCount) {
        this.jobId = jobId;
        this.rowNumber = rowNumber;
        this.sourceRecordKey = sourceRecordKey == null || sourceRecordKey.length() <= 200
                ? sourceRecordKey : sourceRecordKey.substring(0, 200);
        this.errorCode = errorCode;
        this.message = message.length() > 500 ? message.substring(0, 497) + "..." : message;
        this.retryable = retryable;
        this.attemptCount = attemptCount;
    }

    public Long getId() { return id; }
    public Long getJobId() { return jobId; }
    public int getRowNumber() { return rowNumber; }
    public String getSourceRecordKey() { return sourceRecordKey; }
    public String getErrorCode() { return errorCode; }
    public String getMessage() { return message; }
    public boolean isRetryable() { return retryable; }
    public int getAttemptCount() { return attemptCount; }
}
