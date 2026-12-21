package com.nexora.ingestion.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionErrorRepository;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionJobRepository;
import com.nexora.ingestion.domain.IngestionStatus;
import com.nexora.ingestion.domain.JobCounters;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Job bookkeeping in short transactions of its own, separate from the row transactions,
 * so the job row (RUNNING, then its final status) is visible even while rows are processed.
 */
@Component
class IngestionJobRecorder {

    private final IngestionJobRepository jobs;
    private final IngestionErrorRepository errors;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final Clock clock;

    IngestionJobRecorder(IngestionJobRepository jobs, IngestionErrorRepository errors, JdbcTemplate jdbc,
                         AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.jobs = jobs;
        this.errors = errors;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long start(long sourceId, String fileName, String sha256, byte[] content) {
        long jobId = jobs.save(new IngestionJob(sourceId, fileName, sha256, clock.instant())).getId();
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", jobId, content);
        audit.record(AuditAction.IMPORT_STARTED, jobId,
                Map.of("sourceId", sourceId, "fileName", fileName, "sha256", sha256));
        return jobId;
    }

    record Retry(long jobId, byte[] content) {
    }

    /** Creates the next attempt and hands it the stored file. The row lock makes a second click get 409. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Retry startRetry(long previousJobId) {
        IngestionJob previous = jobs.findByIdForUpdate(previousJobId)
                .orElseThrow(() -> new ResourceNotFoundException("Ingestion job", previousJobId));
        if (!previous.isRetryable()) {
            throw new ConflictException("Job " + previousJobId + " cannot be retried: it was already retried, is still "
                    + "running, or has no errors that a retry could fix. Correct the file and import it again");
        }
        long jobId = jobs.save(previous.retry(clock.instant())).getId();
        jdbc.update("update ingestion_payloads set job_id = ? where job_id = ?", jobId, previousJobId);
        byte[] content = jdbc.queryForObject("select content from ingestion_payloads where job_id = ?", byte[].class, jobId);
        audit.record(AuditAction.IMPORT_RETRIED, jobId,
                Map.of("sourceId", previous.getSourceId(), "retryOfJobId", previousJobId));
        return new Retry(jobId, content);
    }

    /** See {@link InterruptedJobRecovery}. Jobs from before payloads were stored cannot be retried. */
    @Transactional
    public int failInterrupted(Instant startedBefore) {
        List<IngestionJob> running = jobs.findByStatusAndStartedAtBefore(IngestionStatus.RUNNING, startedBefore);
        for (IngestionJob job : running) {
            String reason = "The server stopped while this import was running. Rows already saved are kept";
            job.fail(reason, clock.instant());
            boolean hasFile = jdbc.queryForObject("select exists (select 1 from ingestion_payloads where job_id = ?)",
                    Boolean.class, job.getId());
            if (hasFile) {
                job.allowRetry();
            }
            errors.save(new IngestionError(job.getId(), 0, null, "INTERRUPTED", reason, hasFile, 1));
        }
        return running.size();
    }

    private void deletePayload(long jobId) {
        jdbc.update("delete from ingestion_payloads where job_id = ?", jobId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob fail(long jobId, String reason) {
        IngestionJob job = jobs.findById(jobId).orElseThrow();
        job.fail(reason, clock.instant());
        errors.save(new IngestionError(jobId, 0, null, "INVALID_FILE", reason, false, 1));
        deletePayload(jobId);
        return job;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob finish(long jobId, JobCounters counters, List<IngestionError> rowErrors) {
        IngestionJob job = jobs.findById(jobId).orElseThrow();
        errors.saveAll(rowErrors);
        job.finish(counters, clock.instant());
        if (rowErrors.stream().anyMatch(IngestionError::isRetryable)) {
            job.allowRetry();
        } else {
            deletePayload(jobId);
        }
        return job;
    }
}
