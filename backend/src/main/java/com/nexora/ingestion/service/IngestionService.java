package com.nexora.ingestion.service;

import com.nexora.alerts.service.AlertFailureService;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.ingestion.adapter.CsvSourceAdapter;
import com.nexora.ingestion.adapter.SourceFetcher;
import com.nexora.ingestion.adapter.SourceFormatException;
import com.nexora.ingestion.adapter.SourceRecord;
import com.nexora.ingestion.adapter.SourceRecordAdapter;
import com.nexora.ingestion.adapter.SourceUnavailableException;
import com.nexora.ingestion.domain.IngestionError;
import com.nexora.ingestion.domain.IngestionErrorRepository;
import com.nexora.ingestion.domain.IngestionJob;
import com.nexora.ingestion.domain.IngestionJobRepository;
import com.nexora.ingestion.domain.IngestionStatus;
import com.nexora.ingestion.domain.JobCounters;
import com.nexora.ingestion.domain.JobKind;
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
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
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
 * Runs an import, in the request or from the queue: create job, read through the adapter or fetcher, validate and normalize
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
    private final TransientRetry rowRetry;
    private final TransientRetry fetchRetry;
    private final Map<String, SourceFetcher> fetchers;
    private final int maxRows;
    private final MeterRegistry meters;
    private final AlertFailureService alertFailures;
    private final StoppedJobs stoppedJobs;

    public IngestionService(SourceRepository sources, IngestionJobRepository jobs, IngestionErrorRepository errors,
                            IngestionJobRecorder recorder, ListingImportWriter writer,
                            IngestionProperties properties, List<SourceFetcher> fetchers, Clock clock,
                            MeterRegistry meters, AlertFailureService alertFailures, StoppedJobs stoppedJobs) {
        this.stoppedJobs = stoppedJobs;
        this.alertFailures = alertFailures;
        this.meters = meters;
        this.sources = sources;
        this.jobs = jobs;
        this.errors = errors;
        this.recorder = recorder;
        this.writer = writer;
        this.csvAdapter = new CsvSourceAdapter(properties.maxRows());
        this.maxRows = properties.maxRows();
        this.fetchers = fetchers.stream().collect(Collectors.toMap(SourceFetcher::key, Function.identity()));
        this.rowRetry = new TransientRetry(TransientRetry::isTransientDatabaseFailure, properties.rowMaxAttempts(),
                properties.rowRetryDelay().toMillis(), Long.MAX_VALUE, () -> ThreadLocalRandom.current().nextDouble(),
                Thread::sleep, meters.counter("nexora.ingestion.retries", "of", "row")::increment);
        this.fetchRetry = new TransientRetry(SourceUnavailableException.class::isInstance, properties.fetchMaxAttempts(),
                properties.fetchRetryDelay().toMillis(), properties.fetchMaxDelay().toMillis(),
                () -> ThreadLocalRandom.current().nextDouble(), Thread::sleep,
                meters.counter("nexora.ingestion.retries", "of", "fetch")::increment);
        this.normalizer = new ListingRecordNormalizer(properties.allowedCurrencies(), properties.maxClockSkew(), clock);
    }

    /** @param queued true: returns the PENDING job at once and the worker imports the file */
    public IngestionJob importCsv(long sourceId, String fileName, byte[] content, boolean queued) {
        requireActive(sourceId);
        IngestionJob job = recorder.start(sourceId, fileName, sha256(content), content, queued);
        return queued ? job : runNow(job.getId(), sourceId, () -> content);
    }

    /** Queues reading a source over the network. */
    public IngestionJob queueFetch(long sourceId) {
        Source source = requireActive(sourceId);
        if (source.getFetcher() == null) {
            throw new ConflictException("Source " + sourceId + " has no API to fetch from; import a file instead");
        }
        return recorder.queueFetch(sourceId, source.getFetcher());
    }

    /** The same for the application itself, on a schedule. */
    public boolean queueScheduledFetch(long sourceId) {
        return recorder.queueScheduledFetch(sourceId);
    }

    /**
     * Runs a failed job again as a new job: a stored file is replayed, a source is fetched again (always queued).
     * Rows that were already saved count as duplicates, so only the missing ones are written.
     */
    public IngestionJob retry(long jobId, boolean queued) {
        long sourceId = getJob(jobId).getSourceId();
        requireActive(sourceId);
        IngestionJob next = recorder.startRetry(jobId, queued);
        return next.getStatus() == IngestionStatus.PENDING ? next
                : runNow(next.getId(), sourceId, () -> recorder.payload(next.getId()));
    }

    /** Within a request: the caller gets the error, and the job must not stay RUNNING because of it. */
    private IngestionJob runNow(long jobId, long sourceId, Supplier<byte[]> content) {
        try {
            return runFile(jobId, sourceId, content.get());
        } catch (RuntimeException e) {
            stoppedJobs.stopped(jobId, e);
            throw e;
        }
    }

    /** Only while the job still waits in the queue. */
    public IngestionJob cancel(long jobId) {
        return recorder.cancel(jobId);
    }

    /** Called by the worker for a job it has claimed. */
    void runClaimed(long jobId) {
        IngestionJob job = getJob(jobId);
        if (job.getKind() == JobKind.FETCH) {
            runFetch(jobId, sources.findById(job.getSourceId()).orElseThrow());
        } else {
            runFile(jobId, job.getSourceId(), recorder.payload(jobId));
        }
    }

    private Source requireActive(long sourceId) {
        Source source = sources.findById(sourceId).orElseThrow(() -> new ResourceNotFoundException("Source", sourceId));
        if (!source.isActive()) {
            throw new ConflictException("Source " + sourceId + " is " + source.getStatus() + "; imports are disabled");
        }
        return source;
    }

    private IngestionJob runFile(long jobId, long sourceId, byte[] content) {
        long started = System.nanoTime();
        try {
            return save(jobId, sourceId, csvAdapter.format(), csvAdapter.read(new ByteArrayInputStream(content)), started);
        } catch (SourceFormatException | IOException e) {
            return failed(jobId, sourceId, "INVALID_FILE", e.getMessage(), false, 1, started);
        }
    }

    /** Reads every page before saving anything, so a source that fails halfway leaves no half-updated prices. */
    private IngestionJob runFetch(long jobId, Source source) {
        long started = System.nanoTime();
        SourceFetcher fetcher = fetchers.get(source.getFetcher());
        if (fetcher == null) {
            return failed(jobId, source.getId(), "INVALID_SOURCE", "Unknown fetcher " + source.getFetcher(), false, 1, started);
        }
        List<SourceRecord> records = new ArrayList<>();
        try {
            SourceFetcher.Page page;
            int number = 0;
            do {
                page = fetchPage(fetcher, number++);
                for (SourceRecord r : page.records()) {
                    records.add(new SourceRecord(records.size() + 1, r.recordKey(), r.fields(), r.parseError()));
                }
                if (records.size() > maxRows) {
                    throw new SourceFormatException("The source has more than " + maxRows + " records");
                }
                if (page.records().isEmpty() && !page.last()) {
                    throw new SourceFormatException("The source sent an empty page that is not the last one");
                }
            } while (!page.last());
        } catch (SourceFormatException e) {
            return failed(jobId, source.getId(), "INVALID_RESPONSE", e.getMessage(), false, 1, started);
        } catch (TransientRetry.ExhaustedException e) {
            return failed(jobId, source.getId(), "SOURCE_UNAVAILABLE", "Gave up after " + e.attempts() + " attempts: "
                    + e.getCause().getMessage(), true, e.attempts(), started);
        }
        return save(jobId, source.getId(), fetcher.key(), records, started);
    }

    private SourceFetcher.Page fetchPage(SourceFetcher fetcher, int page) throws SourceFormatException {
        // The retry only takes suppliers, so a permanent failure is carried out as a value.
        Object result = fetchRetry.call(() -> {
            try {
                return fetcher.fetch(page);
            } catch (SourceFormatException e) {
                return e;
            }
        });
        if (result instanceof SourceFormatException e) {
            throw e;
        }
        return (SourceFetcher.Page) result;
    }

    private IngestionJob failed(long jobId, long sourceId, String code, String reason, boolean retryable, int attempts,
                                long startedNanos) {
        log.atWarn().addKeyValue("jobId", jobId).addKeyValue("sourceId", sourceId).log("Ingestion job failed: {}", reason);
        IngestionJob job = recorder.fail(jobId, code, reason, retryable, attempts);
        recordMetrics(job, new JobCounters(), startedNanos);
        return job;
    }

    private IngestionJob save(long jobId, long sourceId, String origin, List<SourceRecord> records, long started) {
        JobCounters counters = new JobCounters();
        List<IngestionError> rowErrors = new ArrayList<>();
        for (SourceRecord record : records) {
            RowResult result = switch (normalizer.normalize(record)) {
                case ListingRecordNormalizer.Rejected rejected -> new RowResult(rejected.errors(), 1);
                case ListingRecordNormalizer.Accepted accepted -> write(jobId, sourceId, origin, accepted.listing(), counters);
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

    /** Per job, by status: nexora.ingestion.duration. Totals: nexora.ingestion.rows by outcome, and new price observations. */
    private void recordMetrics(IngestionJob job, JobCounters counters, long startedNanos) {
        Timer.builder("nexora.ingestion.duration").description("Wall time of one import job")
                .tag("status", String.valueOf(job.getStatus()))
                .register(meters).record(System.nanoTime() - startedNanos, TimeUnit.NANOSECONDS);
        meters.counter("nexora.ingestion.rows", "outcome", "succeeded").increment(counters.succeeded());
        meters.counter("nexora.ingestion.rows", "outcome", "failed").increment(counters.failed());
        meters.counter("nexora.ingestion.rows", "outcome", "duplicate").increment(counters.duplicate());
        meters.counter("nexora.ingestion.observations").increment(counters.observationsCreated());
    }

    /** A row's errors (none means it was committed or was an exact duplicate) and how often it was tried. */
    private record RowResult(List<RowError> errors, int attempts) {
    }

    private RowResult write(long jobId, long sourceId, String origin, NormalizedListing listing, JobCounters counters) {
        try {
            ListingImportWriter.Outcome outcome = writeRow(jobId, sourceId, origin, listing);
            counters.success(outcome.listingCreated(), outcome.observationCreated());
            return new RowResult(List.of(), 1);
        } catch (RowRejectedException e) {
            return new RowResult(List.of(e.error()), 1);
        } catch (TransientRetry.ExhaustedException e) {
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

    /** A price is worth more than the notification about it: if only the alerts fail, the row is saved without them. */
    private ListingImportWriter.Outcome writeRow(long jobId, long sourceId, String origin, NormalizedListing listing) {
        try {
            return rowRetry.call(() -> writer.write(jobId, sourceId, origin, listing, true));
        } catch (ListingImportWriter.AlertFailedException | TransientRetry.ExhaustedException e) {
            if (e instanceof TransientRetry.ExhaustedException
                    && !(e.getCause() instanceof ListingImportWriter.AlertFailedException)) {
                throw e;
            }
            ListingImportWriter.Outcome outcome =
                    rowRetry.call(() -> writer.write(jobId, sourceId, origin, listing, false));
            meters.counter("nexora.alerts.failures").increment();
            ListingImportWriter.AlertFailedException failure = (ListingImportWriter.AlertFailedException)
                    (e instanceof ListingImportWriter.AlertFailedException ? e : e.getCause());
            alertFailures.record(failure.productIds(), jobId, failure.getCause());
            log.error("Job {} line {}: price saved, but its alerts could not be checked", jobId, listing.rowNumber(), e);
            return outcome;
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
