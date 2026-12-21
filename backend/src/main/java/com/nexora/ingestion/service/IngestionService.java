package com.nexora.ingestion.service;

import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.ingestion.adapter.CsvSourceAdapter;
import com.nexora.ingestion.adapter.SourceFormatException;
import com.nexora.ingestion.adapter.SourceRecord;
import com.nexora.ingestion.adapter.SourceRecordAdapter;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionErrorRepository;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionJobRepository;
import com.nexora.ingestion.domain.JobCounters;
import com.nexora.source.domain.Source;
import com.nexora.source.domain.SourceRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs an import synchronously: create job, read through the adapter, validate and normalize
 * each record, write each valid record in its own transaction, then record counts and errors.
 *
 * <p>Deliberately NOT one big transaction: one bad row must not roll back thousands of good ones
 * (spec: "record per-record failures without silently losing the whole batch"). Re-running the
 * same file is safe because every write is idempotent on (source, external id, observed_at).
 */
@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final SourceRepository sources;
    private final IngestionJobRepository jobs;
    private final IngestionErrorRepository errors;
    private final IngestionJobRecorder recorder;
    private final ListingImportWriter writer;
    private final SourceRecordAdapter csvAdapter;
    private final ListingRecordNormalizer normalizer;
    private final RowRetry rowRetry;
    private final MeterRegistry meters;

    public IngestionService(SourceRepository sources, IngestionJobRepository jobs, IngestionErrorRepository errors,
                            IngestionJobRecorder recorder, ListingImportWriter writer,
                            IngestionProperties properties, Clock clock, MeterRegistry meters) {
        this.meters = meters;
        this.sources = sources;
        this.jobs = jobs;
        this.errors = errors;
        this.recorder = recorder;
        this.writer = writer;
        this.csvAdapter = new CsvSourceAdapter(properties.maxRows());
        this.rowRetry = new RowRetry(properties.rowMaxAttempts(), properties.rowRetryDelay().toMillis(),
                () -> ThreadLocalRandom.current().nextDouble(), Thread::sleep);
        this.normalizer = new ListingRecordNormalizer(properties.allowedCurrencies(), properties.maxClockSkew(), clock);
    }

    public IngestionJob importCsv(long sourceId, String fileName, byte[] content) {
        requireActive(sourceId);
        return run(recorder.start(sourceId, fileName, sha256(content), content), sourceId, content);
    }

    /**
     * Runs a failed job's stored file again as a new job. The whole file is replayed: rows that were already saved
     * count as duplicates, so only the missing ones are written.
     */
    public IngestionJob retry(long jobId) {
        long sourceId = getJob(jobId).getSourceId();
        requireActive(sourceId);
        IngestionJobRecorder.Retry retry = recorder.startRetry(jobId);
        return run(retry.jobId(), sourceId, retry.content());
    }

    private void requireActive(long sourceId) {
        Source source = sources.findById(sourceId).orElseThrow(() -> new ResourceNotFoundException("Source", sourceId));
        if (!source.isActive()) {
            throw new ConflictException("Source " + sourceId + " is " + source.getStatus() + "; imports are disabled");
        }
    }

    private IngestionJob run(long jobId, long sourceId, byte[] content) {
        long started = System.nanoTime();
        List<SourceRecord> records;
        try {
            records = csvAdapter.read(new ByteArrayInputStream(content));
        } catch (SourceFormatException | IOException e) {
            log.atWarn().addKeyValue("jobId", jobId).addKeyValue("sourceId", sourceId)
                    .log("Ingestion job failed: {}", e.getMessage());
            IngestionJob failed = recorder.fail(jobId, e.getMessage());
            recordMetrics(failed, new JobCounters(), started);
            return failed;
        }

        JobCounters counters = new JobCounters();
        List<IngestionError> rowErrors = new ArrayList<>();
        for (SourceRecord record : records) {
            RowResult result = switch (normalizer.normalize(record)) {
                case ListingRecordNormalizer.Rejected rejected -> new RowResult(rejected.errors(), 1);
                case ListingRecordNormalizer.Accepted accepted -> write(jobId, sourceId, accepted.listing(), counters);
            };
            if (!result.errors().isEmpty()) {
                counters.failure();
                result.errors().forEach(p -> rowErrors.add(new IngestionError(jobId, record.rowNumber(), record.recordKey(),
                        p.code(), p.message(), p.retryable(), result.attempts())));
            }
        }
        IngestionJob job = recorder.finish(jobId, counters, rowErrors);
        recordMetrics(job, counters, started);
        log.atInfo().addKeyValue("jobId", jobId).addKeyValue("sourceId", sourceId)
                .addKeyValue("status", job.getStatus()).addKeyValue("seen", counters.seen())
                .addKeyValue("succeeded", counters.succeeded()).addKeyValue("failed", counters.failed())
                .addKeyValue("duplicate", counters.duplicate()).addKeyValue("newListings", counters.listingsCreated())
                .addKeyValue("newObservations", counters.observationsCreated())
                .log("Ingestion job {} finished with status {}", jobId, job.getStatus());
        return job;
    }

    /** nexora.ingestion.duration (per job, by status) and nexora.ingestion.rows (by outcome). */
    private void recordMetrics(IngestionJob job, JobCounters counters, long startedNanos) {
        Timer.builder("nexora.ingestion.duration").description("Wall time of one import job")
                .tag("status", String.valueOf(job.getStatus()))
                .register(meters).record(System.nanoTime() - startedNanos, TimeUnit.NANOSECONDS);
        meters.counter("nexora.ingestion.rows", "outcome", "succeeded").increment(counters.succeeded());
        meters.counter("nexora.ingestion.rows", "outcome", "failed").increment(counters.failed());
        meters.counter("nexora.ingestion.rows", "outcome", "duplicate").increment(counters.duplicate());
    }

    /** A row's errors (none means it was committed or was an exact duplicate) and how often it was tried. */
    private record RowResult(List<RowError> errors, int attempts) {
    }

    private RowResult write(long jobId, long sourceId, NormalizedListing listing, JobCounters counters) {
        try {
            ListingImportWriter.Outcome outcome = rowRetry.call(() -> writer.write(jobId, sourceId, listing));
            counters.success(outcome.listingCreated(), outcome.observationCreated());
            return new RowResult(List.of(), 1);
        } catch (RowRejectedException e) {
            return new RowResult(List.of(e.error()), 1);
        } catch (RowRetry.ExhaustedException e) {
            log.warn("Job {} line {}: still failing after {} attempts", jobId, listing.rowNumber(), e.attempts(), e.getCause());
            return new RowResult(List.of(new RowError("DB_TEMPORARY",
                    "the database was busy or another import was writing the same record; retry the job", true)), e.attempts());
        } catch (DataIntegrityViolationException e) {
            log.warn("Job {} line {}: constraint violation", jobId, listing.rowNumber(), e);
            return new RowResult(List.of(new RowError("DB_CONSTRAINT", "a database constraint rejected this row; retry the job",
                    true)), 1);
        } catch (RuntimeException e) {
            log.error("Job {} line {}: unexpected error", jobId, listing.rowNumber(), e);
            return new RowResult(List.of(new RowError("UNEXPECTED", "unexpected error (" + e.getClass().getSimpleName() + ")",
                    true)), 1);
        }
    }

    @Transactional(readOnly = true)
    public IngestionJob getJob(long jobId) {
        return jobs.findById(jobId).orElseThrow(() -> new ResourceNotFoundException("Ingestion job", jobId));
    }

    @Transactional(readOnly = true)
    public Page<IngestionJob> listJobs(int page, int size) {
        return jobs.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "startedAt", "id")));
    }

    @Transactional(readOnly = true)
    public Page<IngestionError> listErrors(long jobId, int page, int size) {
        if (!jobs.existsById(jobId)) {
            throw new ResourceNotFoundException("Ingestion job", jobId);
        }
        return errors.findByJobId(jobId, PageRequest.of(page, size, Sort.by("rowNumber", "id")));
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
