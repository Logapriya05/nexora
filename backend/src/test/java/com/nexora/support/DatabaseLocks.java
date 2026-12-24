package com.nexora.support;

import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;

/** Lets a test hold a row until other transactions wait for it, so that a race happens every time and not by luck. */
public final class DatabaseLocks {

    private DatabaseLocks() {
    }

    public static void awaitWaiting(JdbcTemplate jdbc, int transactions) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (waiting(jdbc) < transactions) {
            if (Instant.now().isAfter(deadline)) {
                throw new AssertionError("Only " + waiting(jdbc) + " of " + transactions + " transactions wait for a lock");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    private static int waiting(JdbcTemplate jdbc) {
        // The statistics are frozen inside a transaction unless they are cleared.
        jdbc.execute("select pg_stat_clear_snapshot()");
        return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
                + " and wait_event_type = 'Lock'", Integer.class);
    }
}
