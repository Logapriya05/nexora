package com.nexora.ingestion.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionErrorRepository;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionJobRepository;
import com.nexora.ingestion.domain.JobCounters;
import java.time.Clock;
import java.util.List;
import java.util.Map;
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
    private final AuditService audit;
    private final Clock clock;

    IngestionJobRecorder(IngestionJobRepository jobs, IngestionErrorRepository errors, AuditService audit,
                         Clock clock) {
        this.audit = audit;
        this.jobs = jobs;
        this.errors = errors;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long start(long sourceId, String fileName, String sha256) {
        long jobId = jobs.save(new IngestionJob(sourceId, fileName, sha256, clock.instant())).getId();
        audit.record(AuditAction.IMPORT_STARTED, jobId,
                Map.of("sourceId", sourceId, "fileName", fileName, "sha256", sha256));
        return jobId;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob fail(long jobId, String reason) {
        IngestionJob job = jobs.findById(jobId).orElseThrow();
        job.fail(reason, clock.instant());
        errors.save(new IngestionError(jobId, 0, null, "INVALID_FILE", reason, false));
        return job;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob finish(long jobId, JobCounters counters, List<IngestionError> rowErrors) {
        IngestionJob job = jobs.findById(jobId).orElseThrow();
        errors.saveAll(rowErrors);
        job.finish(counters, clock.instant());
        return job;
    }
}
