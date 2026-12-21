package com.nexora.ingestion.service;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * nexora.ingestion.*
 *
 * @param maxRows           per file; larger imports belong to a background job (Phase 2)
 * @param allowedCurrencies prices in other currencies are rejected, because the catalog compares
 *                          prices directly and has no FX conversion
 * @param maxClockSkew      how far in the future an observed_at may be before it is rejected
 * @param rowMaxAttempts    how often one row's transaction is tried when the database failure looks temporary
 * @param rowRetryDelay     first backoff; doubles per attempt, with jitter
 */
@ConfigurationProperties("nexora.ingestion")
public record IngestionProperties(
        @DefaultValue("5000") int maxRows,
        @DefaultValue("INR") Set<String> allowedCurrencies,
        @DefaultValue("5m") Duration maxClockSkew,
        @DefaultValue("3") int rowMaxAttempts,
        @DefaultValue("50ms") Duration rowRetryDelay) {
}
