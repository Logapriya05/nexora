package com.nexora.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.ingestion.adapter.SourceUnavailableException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

class TransientRetryTest {

    private final List<Long> sleeps = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger retries = new AtomicInteger();

    private TransientRetry retry(double random) {
        return retry(TransientRetry::isTransientDatabaseFailure, random);
    }

    private TransientRetry retry(Predicate<RuntimeException> isTransient, double random) {
        return new TransientRetry(isTransient, 3, 100, 5_000, () -> random, sleeps::add, retries::incrementAndGet);
    }

    private static DataIntegrityViolationException violation(String sqlState) {
        return new DataIntegrityViolationException("db", new SQLException("db", sqlState));
    }

    @Test
    void lostInsertRaceSucceedsOnTheNextAttempt() {
        String result = retry(1.0).call(() -> {
            if (calls.incrementAndGet() == 1) {
                throw violation("23505");
            }
            return "saved";
        });
        assertThat(result).isEqualTo("saved");
        assertThat(sleeps).containsExactly(100L);
    }

    @Test
    void givesUpAfterMaxAttemptsWithDoublingDelays() {
        assertThatThrownBy(() -> retry(1.0).call(() -> {
            calls.incrementAndGet();
            throw new CannotAcquireLockException("busy");
        })).isInstanceOfSatisfying(TransientRetry.ExhaustedException.class, e -> assertThat(e.attempts()).isEqualTo(3));
        assertThat(calls).hasValue(3);
        assertThat(sleeps).containsExactly(100L, 200L);
        assertThat(retries).hasValue(2);
    }

    @Test
    void jitterNeverGoesBelowHalfTheDelay() {
        assertThatThrownBy(() -> retry(0.0).call(() -> {
            throw violation("40P01");
        })).isInstanceOf(TransientRetry.ExhaustedException.class);
        assertThat(sleeps).containsExactly(50L, 100L);
    }

    @Test
    void permanentFailuresAreNotRepeated() {
        assertThatThrownBy(() -> retry(1.0).call(() -> {
            calls.incrementAndGet();
            throw violation("23514"); // check constraint
        })).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void waitsAsLongAsTheSourceAsksButNotForever() {
        for (long[] c : new long[][] {{2_000, 2}, {5_001, 0}}) {
            sleeps.clear();
            assertThatThrownBy(() -> retry(SourceUnavailableException.class::isInstance, 1.0).call(() -> {
                throw new SourceUnavailableException("429", c[0], null);
            })).isInstanceOf(TransientRetry.ExhaustedException.class);
            assertThat(sleeps).hasSize((int) c[1]).allMatch(s -> s == c[0]);
        }
    }
}
