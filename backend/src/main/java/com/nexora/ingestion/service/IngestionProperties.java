package com.nexora.ingestion.service;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.ingestion.*
 *
 * @param maxRows           per file; also the limit for one fetch
 * @param allowedCurrencies prices in other currencies are rejected, because the catalog compares
 *                          prices directly and has no FX conversion
 * @param maxClockSkew      how far in the future an observed_at may be before it is rejected
 * @param rowMaxAttempts    how often one row's transaction is tried when the database failure looks temporary
 * @param rowRetryDelay     first backoff; doubles per attempt, with jitter
 * @param fetchMaxAttempts  the same for one page read over the network (timeout, 429, 5xx)
 * @param fetchRetryDelay   first backoff for a page; a longer Retry-After from the source wins
 * @param fetchMaxDelay     longest wait; a source that asks for more is given up on, and the job can be retried later
 * @param fetchInterval     how often fetchable sources are read without anyone asking; 0 = only on request
 * @param kafkaGrace       with Kafka: how long a job may wait for its message before the worker takes it from the table
 * @param fileRetention    how long the file of an import that failed is kept for a retry
 */
@ConfigurationProperties("nexora.ingestion")
public record IngestionProperties(
        @DefaultValue("5000") int maxRows,
        @DefaultValue("INR") Set<String> allowedCurrencies,
        @DefaultValue("5m") Duration maxClockSkew,
        @DefaultValue("3") int rowMaxAttempts,
        @DefaultValue("50ms") Duration rowRetryDelay,
        @DefaultValue("4") int fetchMaxAttempts,
        @DefaultValue("500ms") Duration fetchRetryDelay,
        @DefaultValue("30s") Duration fetchMaxDelay,
        @DefaultValue("0") Duration fetchInterval,
        @DefaultValue("30s") Duration kafkaGrace,
        @DefaultValue("30d") Duration fileRetention) {
}
