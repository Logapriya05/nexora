package com.nexora.alerts.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Remembers why the alerts of a product could not be checked and checks them again. The price is already saved, so nothing
 * here can lose it (DECISIONS.md D32, D35).
 */
@Service
public class AlertFailureService {

    private static final Logger log = LoggerFactory.getLogger(AlertFailureService.class);
    private static final Duration RETRY_AFTER = Duration.ofMinutes(1);
    static final int MAX_ATTEMPTS = 5;

    public record AlertFailureDto(Long id, Long productId, Long jobId, String reason, String status, int attempts,
                                  Instant failedAt, Instant lastAttemptAt) {
    }

    private final JdbcTemplate jdbc;
    private final AlertEvaluator evaluator;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public AlertFailureService(JdbcTemplate jdbc, AlertEvaluator evaluator, TransactionTemplate transaction, Clock clock) {
        this.jdbc = jdbc;
        this.evaluator = evaluator;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Never throws: the import goes on even if this cannot be stored either. */
    public void record(Collection<Long> productIds, long jobId, Throwable cause) {
        Timestamp now = Timestamp.from(clock.instant());
        for (Long productId : productIds) {
            try {
                jdbc.update("""
                        insert into alert_failures (canonical_product_id, ingestion_job_id, reason, failed_at, last_attempt_at)
                        values (?, ?, ?, ?, ?)
                        on conflict (canonical_product_id) where status = 'PENDING'
                        do update set ingestion_job_id = excluded.ingestion_job_id, reason = excluded.reason,
                                      last_attempt_at = excluded.last_attempt_at
                        """, productId, jobId, reason(cause), now, now);
            } catch (RuntimeException e) {
                log.error("The failed alert check of product {} could not be stored", productId, e);
            }
        }
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    void retryDue() {
        retryLastTriedBefore(clock.instant().minus(RETRY_AFTER));
    }

    /** @return how many products were checked successfully */
    public int retryLastTriedBefore(Instant time) {
        List<Long> due = jdbc.queryForList(
                "select id from alert_failures where status = 'PENDING' and last_attempt_at <= ? order by id limit 100",
                Long.class, Timestamp.from(time));
        int resolved = 0;
        for (Long id : due) {
            try {
                transaction.executeWithoutResult(tx -> {
                    Long productId = jdbc.queryForObject(
                            "select canonical_product_id from alert_failures where id = ?", Long.class, id);
                    evaluator.offersChanged(List.of(productId));
                    jdbc.update("update alert_failures set status = 'RESOLVED', last_attempt_at = ? where id = ?",
                            Timestamp.from(clock.instant()), id);
                });
                resolved++;
            } catch (RuntimeException e) {
                jdbc.update("""
                        update alert_failures set attempts = attempts + 1, reason = ?, last_attempt_at = ?,
                               status = case when attempts + 1 >= ? then 'GAVE_UP' else status end
                        where id = ?
                        """, reason(e), Timestamp.from(clock.instant()), MAX_ATTEMPTS, id);
                log.warn("Checking the alerts of failure {} again did not work", id, e);
            }
        }
        return resolved;
    }

    /** Newest first. */
    public List<AlertFailureDto> latest(int limit) {
        return jdbc.query("select * from alert_failures order by id desc limit ?", (rs, i) -> new AlertFailureDto(
                rs.getLong("id"), rs.getLong("canonical_product_id"), rs.getObject("ingestion_job_id", Long.class),
                rs.getString("reason"), rs.getString("status"), rs.getInt("attempts"),
                rs.getTimestamp("failed_at").toInstant(), rs.getTimestamp("last_attempt_at").toInstant()), limit);
    }

    /** The kind of error only: messages of the database can contain data. The full error is in the log. */
    private static String reason(Throwable cause) {
        return cause == null ? "unknown" : cause.getClass().getSimpleName();
    }
}
