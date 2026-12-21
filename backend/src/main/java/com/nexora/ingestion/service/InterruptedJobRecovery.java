package com.nexora.ingestion.service;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Imports run inside a request, so a RUNNING job that is older than this process was cut off by a crash or restart.
 * Marks it FAILED and retryable. The start time matters: requests are already accepted when runners execute. Assumes one application instance (docs/known-limitations.md).
 */
@Component
class InterruptedJobRecovery implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InterruptedJobRecovery.class);

    private final IngestionJobRecorder recorder;
    private final Instant processStart;

    InterruptedJobRecovery(IngestionJobRecorder recorder, Clock clock) {
        this.processStart = clock.instant();
        this.recorder = recorder;
    }

    @Override
    public void run(ApplicationArguments args) {
        int interrupted = recorder.failInterrupted(processStart);
        if (interrupted > 0) {
            log.warn("Marked {} interrupted ingestion job(s) as FAILED", interrupted);
        }
    }
}
