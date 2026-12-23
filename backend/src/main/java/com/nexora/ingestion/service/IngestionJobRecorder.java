package com.nexora.ingestion.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.common.cache.CatalogChanged;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionErrorRepository;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionJobRepository;
import com.nexora.ingestion.domain.IngestionStatus;
import com.nexora.ingestion.domain.JobCounters;
import com.nexora.ingestion.domain.JobKind;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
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
    private final ApplicationEventPublisher events;
    private final Clock clock;

    IngestionJobRecorder(IngestionJobRepository jobs, IngestionErrorRepository errors, JdbcTemplate jdbc,
                         AuditService audit, ApplicationEventPublisher events, Clock clock) {
        this.events = events;
        this.jdbc = jdbc;
        this.audit = audit;
        this.jobs = jobs;
        this.errors = errors;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob start(long sourceId, String fileName, String sha256, byte[] content, boolean queued) {
        IngestionJob job = new IngestionJob(sourceId, fileName, sha256, clock.instant());
        long jobId = jobs.save(queued ? job.queue() : job).getId();
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", jobId, content);
        audit.record(AuditAction.IMPORT_STARTED, jobId,
                Map.of("sourceId", sourceId, "fileName", fileName, "sha256", sha256));
        announceIfWaiting(job);
        return job;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob queueFetch(long sourceId, String fetcher) {
        IngestionJob job = saveFetch(IngestionJob.fetch(sourceId, fetcher, clock.instant()));
        audit.record(AuditAction.IMPORT_STARTED, job.getId(), Map.of("sourceId", sourceId, "fetcher", fetcher));
        announceIfWaiting(job);
        return job;
    }

    /** For Kafka, if it is used; otherwise nobody listens and the worker finds the row. */
    private void announceIfWaiting(IngestionJob job) {
        if (job.getStatus() == IngestionStatus.PENDING) {
            events.publishEvent(new JobQueued(job.getId(), job.getSourceId()));
        }
    }

    private int insertAndAnnounce(String sql, Object... values) {
        List<JobQueued> queued = jdbc.query(sql + " returning id, source_id",
                (rs, i) -> new JobQueued(rs.getLong("id"), rs.getLong("source_id")), values);
        queued.forEach(events::publishEvent);
        return queued.size();
    }

    /** The partial unique index decides, so two clicks or two instances cannot both queue a fetch. */
    private IngestionJob saveFetch(IngestionJob job) {
        try {
            return jobs.saveAndFlush(job);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Source " + job.getSourceId() + " is already being fetched; wait for that job to finish");
        }
    }

    /**
     * One source, now, without an audit row because nobody asked for it.
     *
     * @return false when the source is paused or already has an unfinished fetch
     */
    @Transactional
    public boolean queueScheduledFetch(long sourceId) {
        return insertAndAnnounce("""
                insert into ingestion_jobs (source_id, status, kind, file_name, started_at)
                select id, 'PENDING', 'FETCH', fetcher, ? from sources
                where id = ? and fetcher is not null and status = 'ACTIVE'
                on conflict do nothing
                """, Timestamp.from(clock.instant()), sourceId) == 1;
    }

    /** No audit row: nobody asked for these. */
    @Transactional
    public int queueDueFetches(Duration interval) {
        Instant now = clock.instant();
        return insertAndAnnounce("""
                insert into ingestion_jobs (source_id, status, kind, file_name, started_at)
                select s.id, 'PENDING', 'FETCH', s.fetcher, ?
                from sources s
                where s.fetcher is not null and s.status = 'ACTIVE'
                  and not exists (select 1 from ingestion_jobs j
                                  where j.source_id = s.id and j.kind = 'FETCH' and j.started_at > ?)
                on conflict do nothing
                """, Timestamp.from(now), Timestamp.from(now.minus(interval)));
    }

    /** Marks the next queued job RUNNING, which makes it this worker's. */
    @Transactional
    public OptionalLong claimNext() {
        return start(jobs.lockNextPending());
    }

    /** The same, but only for jobs that wait longer than they should with Kafka. */
    @Transactional
    public OptionalLong claimNextQueuedBefore(Instant time) {
        return start(jobs.lockNextPendingBefore(time));
    }

    private OptionalLong start(Optional<IngestionJob> next) {
        return next.map(job -> {
            job.start(clock.instant());
            return OptionalLong.of(job.getId());
        }).orElseGet(OptionalLong::empty);
    }

    /**
     * Takes this job, if it still waits and its source is active. The row lock lets only one of several callers have it.
     *
     * @return false when there is nothing to do: taken, finished, cancelled, or its source is paused
     */
    @Transactional
    public boolean claim(long jobId) {
        Optional<IngestionJob> job = jobs.lockPending(jobId);
        job.ifPresent(j -> j.start(clock.instant()));
        return job.isPresent();
    }

    public byte[] payload(long jobId) {
        return jdbc.queryForObject("select content from ingestion_payloads where job_id = ?", byte[].class, jobId);
    }

    /** Creates the next attempt and hands it the stored file, if there is one. The row lock makes a second click get 409. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob startRetry(long previousJobId, boolean queued) {
        IngestionJob previous = jobs.findByIdForUpdate(previousJobId)
                .orElseThrow(() -> new ResourceNotFoundException("Ingestion job", previousJobId));
        if (!previous.isRetryable()) {
            throw new ConflictException("Job " + previousJobId + " cannot be retried: it was already retried, is still "
                    + "running, or has no errors that a retry could fix. Correct the file and import it again");
        }
        IngestionJob next = previous.retry(clock.instant());
        if (next.getKind() == JobKind.FETCH) {
            saveFetch(next);
        } else {
            jobs.save(queued ? next.queue() : next);
        }
        long jobId = next.getId();
        jdbc.update("update ingestion_payloads set job_id = ? where job_id = ?", jobId, previousJobId);
        audit.record(AuditAction.IMPORT_RETRIED, jobId,
                Map.of("sourceId", previous.getSourceId(), "retryOfJobId", previousJobId));
        announceIfWaiting(next);
        return next;
    }

    /** The row lock decides against the worker: either it has claimed the job, or the job is cancelled. */
    @Transactional
    public IngestionJob cancel(long jobId) {
        IngestionJob job = jobs.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Ingestion job", jobId));
        if (job.getStatus() != IngestionStatus.PENDING) {
            throw new ConflictException("Job " + jobId + " is " + job.getStatus() + "; only a waiting job can be cancelled");
        }
        job.cancel(clock.instant());
        deletePayload(jobId);
        audit.record(AuditAction.IMPORT_CANCELLED, jobId, Map.of("sourceId", job.getSourceId()));
        return job;
    }

    /** See {@link InterruptedJobRecovery}. Jobs from before payloads were stored cannot be retried. */
    @Transactional
    public int failInterrupted(Instant startedBefore) {
        List<IngestionJob> running = jobs.findByStatusAndStartedAtBefore(IngestionStatus.RUNNING, startedBefore);
        for (IngestionJob job : running) {
            String reason = "The server stopped while this import was running. Rows already saved are kept";
            job.fail(reason, clock.instant());
            boolean canRunAgain = job.getKind() == JobKind.FETCH || jdbc.queryForObject("select exists (select 1 from ingestion_payloads where job_id = ?)",
                    Boolean.class, job.getId());
            if (canRunAgain) {
                job.allowRetry();
            }
            errors.save(new IngestionError(job.getId(), 0, null, "INTERRUPTED", reason, canRunAgain, 1));
        }
        return running.size();
    }

    /** Files nobody retried. Their jobs stay in the list but cannot be run again; the row locks decide against a retry. */
    @Transactional
    public int deleteFilesOfJobsFinishedBefore(Instant time) {
        List<Long> expired = jdbc.queryForList("""
                select j.id from ingestion_jobs j join ingestion_payloads p on p.job_id = j.id
                where j.completed_at < ? order by j.id for update of j""", Long.class, Timestamp.from(time));
        for (Long jobId : expired) {
            jdbc.update("update ingestion_jobs set retryable = false where id = ?", jobId);
            deletePayload(jobId);
        }
        return expired.size();
    }

    private void deletePayload(long jobId) {
        jdbc.update("delete from ingestion_payloads where job_id = ?", jobId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob fail(long jobId, String code, String reason, boolean retryable, int attempts) {
        IngestionJob job = jobs.findById(jobId).orElseThrow();
        job.fail(reason, clock.instant());
        events.publishEvent(new CatalogChanged()); // it may have saved rows before it stopped
        errors.save(new IngestionError(jobId, 0, null, code, reason, retryable, attempts));
        if (retryable) {
            job.allowRetry();
        } else {
            deletePayload(jobId);
        }
        return job;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IngestionJob finish(long jobId, JobCounters counters, List<IngestionError> rowErrors) {
        IngestionJob job = jobs.findById(jobId).orElseThrow();
        errors.saveAll(rowErrors);
        job.finish(counters, clock.instant());
        if (counters.observationsCreated() > 0) {
            events.publishEvent(new CatalogChanged());
        }
        if (rowErrors.stream().anyMatch(IngestionError::isRetryable)) {
            job.allowRetry();
        } else {
            deletePayload(jobId);
        }
        return job;
    }
}
