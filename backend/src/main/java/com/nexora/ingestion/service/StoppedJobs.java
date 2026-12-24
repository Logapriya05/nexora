package com.nexora.ingestion.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends jobs whose import stopped with an unexpected error. When the database itself is the problem, this cannot be saved
 * either, so the job is remembered here and saved as soon as the database answers. Without that it would stay RUNNING,
 * and could not be retried, until the next restart ({@link InterruptedJobRecovery}).
 */
@Component
class StoppedJobs {

    private static final Logger log = LoggerFactory.getLogger(StoppedJobs.class);

    private final IngestionJobRecorder recorder;
    /** Job id to reason. Only this process knows that these are over, so other instances' jobs are never touched. */
    private final Map<Long, String> unsaved = new ConcurrentHashMap<>();

    StoppedJobs(IngestionJobRecorder recorder) {
        this.recorder = recorder;
    }

    void stopped(long jobId, RuntimeException cause) {
        log.error("Ingestion job {} stopped unexpectedly", jobId, cause);
        String reason = "The import stopped unexpectedly (" + cause.getClass().getSimpleName() + "). Rows already saved are kept";
        try {
            recorder.failIfRunning(jobId, reason);
        } catch (RuntimeException e) {
            log.warn("The end of ingestion job {} cannot be saved yet: {}", jobId, e.getMessage());
            unsaved.put(jobId, reason);
        }
    }

    @Scheduled(fixedDelayString = "${nexora.ingestion.poll-interval:1s}")
    void saveRemembered() {
        for (Map.Entry<Long, String> job : unsaved.entrySet()) {
            try {
                recorder.failIfRunning(job.getKey(), job.getValue());
            } catch (RuntimeException e) {
                log.debug("The end of ingestion job {} still cannot be saved", job.getKey(), e);
                return;
            }
            unsaved.remove(job.getKey());
            log.info("The end of ingestion job {} is saved now", job.getKey());
        }
    }
}
