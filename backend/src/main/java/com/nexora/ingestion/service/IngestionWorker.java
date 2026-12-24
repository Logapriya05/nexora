package com.nexora.ingestion.service;

import java.time.Clock;
import java.time.Duration;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs queued jobs one at a time, oldest first. The queue is the ingestion_jobs table: jobs survive a restart and
 * need no message broker. Two application instances never take the same job (FOR UPDATE SKIP LOCKED).
 */
@Component
class IngestionWorker {

    private static final Logger log = LoggerFactory.getLogger(IngestionWorker.class);

    private final IngestionJobRecorder recorder;
    private final IngestionService ingestion;
    private final Duration fetchInterval;
    private final Duration fileRetention;
    private final Clock clock;

    IngestionWorker(IngestionJobRecorder recorder, IngestionService ingestion, IngestionProperties properties, Clock clock) {
        this.fileRetention = properties.fileRetention();
        this.clock = clock;
        this.recorder = recorder;
        this.ingestion = ingestion;
        this.fetchInterval = properties.fetchInterval();
    }

    @Scheduled(fixedDelayString = "${nexora.ingestion.poll-interval:1s}")
    void runQueuedJobs() {
        for (OptionalLong job = recorder.claimNext(); job.isPresent(); job = recorder.claimNext()) {
            run(job.getAsLong());
        }
    }

    /** Runs a claimed job. It always ends with a result, so nobody has to run it again. */
    private void run(long jobId) {
        try {
            ingestion.runClaimed(jobId);
        } catch (RuntimeException e) {
            log.error("Ingestion job {} stopped unexpectedly", jobId, e);
            recorder.fail(jobId, "UNEXPECTED",
                    "The import stopped unexpectedly (" + e.getClass().getSimpleName() + "). Rows already saved are kept", true, 1);
        }
    }

    /** Queues sources whose last fetch is older than nexora.ingestion.fetch-interval; 0 turns this off. */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT10S")
    void queueDueFetches() {
        if (fetchInterval.isPositive()) {
            int queued = recorder.queueDueFetches(fetchInterval);
            if (queued > 0) {
                log.info("Queued {} scheduled fetch(es)", queued);
            }
        }
    }

    @Scheduled(fixedDelayString = "PT6H", initialDelayString = "PT3M")
    void deleteOldFiles() {
        int deleted = recorder.deleteFilesOfJobsFinishedBefore(clock.instant().minus(fileRetention));
        if (deleted > 0) {
            log.info("Deleted {} stored import file(s) older than {} days", deleted, fileRetention.toDays());
        }
    }
}
