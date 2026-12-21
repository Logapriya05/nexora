package com.nexora.ingestion.service;

import java.sql.SQLException;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import org.springframework.dao.TransientDataAccessException;

/**
 * Repeats one row's transaction when the database failure is likely to pass: at most {@code maxAttempts} times, with
 * exponential backoff and jitter. Validation errors and other permanent failures are thrown on the first attempt.
 */
final class RowRetry {

    /** Another import inserted the same key first (23505), serialization failure (40001), deadlock (40P01). */
    private static final Set<String> TRANSIENT_SQL_STATES = Set.of("23505", "40001", "40P01");

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    /** The last failure and how many attempts were made. */
    static final class ExhaustedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final int attempts;

        ExhaustedException(int attempts, RuntimeException last) {
            super(last);
            this.attempts = attempts;
        }

        int attempts() {
            return attempts;
        }
    }

    private final int maxAttempts;
    private final long baseDelayMillis;
    private final DoubleSupplier random;
    private final Sleeper sleeper;

    RowRetry(int maxAttempts, long baseDelayMillis, DoubleSupplier random, Sleeper sleeper) {
        this.maxAttempts = maxAttempts;
        this.baseDelayMillis = baseDelayMillis;
        this.random = random;
        this.sleeper = sleeper;
    }

    <T> T call(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return work.get();
            } catch (RuntimeException e) {
                if (!isTransient(e)) {
                    throw e;
                }
                if (attempt >= maxAttempts || !pause(attempt)) {
                    throw new ExhaustedException(attempt, e);
                }
            }
        }
    }

    /** Waits between 50% and 100% of base * 2^(attempt-1), so parallel imports do not collide again in step. */
    private boolean pause(int attempt) {
        long full = baseDelayMillis << (attempt - 1);
        try {
            sleeper.sleep(Math.round(full * (0.5 + 0.5 * random.getAsDouble())));
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    static boolean isTransient(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof TransientDataAccessException
                    || t instanceof SQLException sql && TRANSIENT_SQL_STATES.contains(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
