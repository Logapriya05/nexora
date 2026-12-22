package com.nexora.ingestion.service;

import com.nexora.ingestion.adapter.SourceUnavailableException;
import java.sql.SQLException;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.dao.TransientDataAccessException;

/**
 * Repeats work when its failure is likely to pass (a row's transaction, a page read over the network): at most {@code maxAttempts} times, with
 * exponential backoff and jitter. Validation errors and other permanent failures are thrown on the first attempt.
 */
final class TransientRetry {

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

    private final Predicate<RuntimeException> isTransient;
    private final Runnable onRetry;
    private final long maxDelayMillis;
    private final int maxAttempts;
    private final long baseDelayMillis;
    private final DoubleSupplier random;
    private final Sleeper sleeper;

    /** @param maxDelayMillis also the longest Retry-After that is waited for; a longer one ends the attempts */
    TransientRetry(Predicate<RuntimeException> isTransient, int maxAttempts, long baseDelayMillis, long maxDelayMillis,
                   DoubleSupplier random, Sleeper sleeper, Runnable onRetry) {
        this.isTransient = isTransient;
        this.maxDelayMillis = maxDelayMillis;
        this.onRetry = onRetry;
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
                if (!isTransient.test(e)) {
                    throw e;
                }
                if (attempt >= maxAttempts || !pause(attempt, e)) {
                    throw new ExhaustedException(attempt, e);
                }
                onRetry.run();
            }
        }
    }

    /**
     * Waits between 50% and 100% of base * 2^(attempt-1), so parallel imports do not collide again in step, but at
     * least as long as the source asked for.
     */
    private boolean pause(int attempt, RuntimeException failure) {
        long requested = failure instanceof SourceUnavailableException unavailable ? unavailable.retryAfterMillis() : 0;
        if (requested > maxDelayMillis) {
            return false;
        }
        long full = Math.min(baseDelayMillis << (attempt - 1), maxDelayMillis);
        long delay = Math.round(full * (0.5 + 0.5 * random.getAsDouble()));
        try {
            sleeper.sleep(Math.max(delay, requested));
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    static boolean isTransientDatabaseFailure(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof TransientDataAccessException
                    || t instanceof SQLException sql && TRANSIENT_SQL_STATES.contains(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
