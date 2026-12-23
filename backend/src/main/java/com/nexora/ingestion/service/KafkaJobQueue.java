package com.nexora.ingestion.service;

import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Hands waiting jobs to the workers at once instead of at the next look into the table, and lets different sources be
 * imported at the same time, also by several instances (DECISIONS.md D44). The message carries only the job's id: the row
 * in ingestion_jobs says what to do and whether it is still to be done. So a message can be lost (the worker
 * finds the row later, see {@link IngestionWorker}) or come twice (the second one finds the job taken).
 */
@Component
@ConditionalOnExpression(KafkaJobQueue.ENABLED)
class KafkaJobQueue {

    static final String ENABLED = "!environment.getProperty('spring.kafka.bootstrap-servers', '').isBlank()";
    static final String TOPIC = "nexora.import-jobs";

    private static final Logger log = LoggerFactory.getLogger(KafkaJobQueue.class);

    private final KafkaTemplate<String, String> kafka;
    private final IngestionJobRecorder recorder;
    private final IngestionWorker worker;
    private final MeterRegistry meters;

    KafkaJobQueue(KafkaTemplate<String, String> kafka, IngestionJobRecorder recorder, IngestionWorker worker,
                  MeterRegistry meters) {
        this.kafka = kafka;
        this.recorder = recorder;
        this.worker = worker;
        this.meters = meters;
    }

    /** The source is the key, so the jobs of one source are in one partition and run in their order. */
    @TransactionalEventListener
    void send(JobQueued job) {
        try {
            kafka.send(TOPIC, String.valueOf(job.sourceId()), String.valueOf(job.jobId())).whenComplete((sent, failure) -> {
                if (failure != null) {
                    notSent(job, failure);
                }
            });
        } catch (RuntimeException e) {
            notSent(job, e);
        }
    }

    private void notSent(JobQueued job, Throwable failure) {
        meters.counter("nexora.ingestion.messages", "result", "not_sent").increment();
        log.warn("Job {} was not announced in Kafka; the worker takes it from the table later", job.jobId(), failure);
    }

    @KafkaListener(topics = TOPIC)
    void receive(String jobId) {
        long id = Long.parseLong(jobId);
        boolean mine = recorder.claim(id);
        meters.counter("nexora.ingestion.messages", "result", mine ? "run" : "skipped").increment();
        if (mine) {
            worker.run(id);
        }
    }

    @Configuration
    @ConditionalOnExpression(ENABLED)
    static class Setup {

        /** At most this many sources are imported at the same time, by all instances together. */
        static final int PARTITIONS = 3;

        @Bean
        NewTopic importJobsTopic() {
            return TopicBuilder.name(TOPIC).partitions(PARTITIONS).build();
        }

        /** Tries a message again when PostgreSQL was away for a moment. After that it is dropped, because the row still waits. */
        @Bean
        CommonErrorHandler importJobErrors() {
            DefaultErrorHandler handler = new DefaultErrorHandler((message, e) ->
                    log.error("Message {} of {} is given up", message.value(), message.topic(), e), new FixedBackOff(1000, 3));
            handler.addNotRetryableExceptions(NumberFormatException.class);
            return handler;
        }
    }
}
