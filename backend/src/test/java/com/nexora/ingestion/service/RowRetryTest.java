package com.nexora.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

class RowRetryTest {

    private final List<Long> sleeps = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();

    private RowRetry retry(double random) {
        return new RowRetry(3, 100, () -> random, sleeps::add);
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
        })).isInstanceOfSatisfying(RowRetry.ExhaustedException.class, e -> assertThat(e.attempts()).isEqualTo(3));
        assertThat(calls).hasValue(3);
        assertThat(sleeps).containsExactly(100L, 200L);
    }

    @Test
    void jitterNeverGoesBelowHalfTheDelay() {
        assertThatThrownBy(() -> retry(0.0).call(() -> {
            throw violation("40P01");
        })).isInstanceOf(RowRetry.ExhaustedException.class);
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
}
