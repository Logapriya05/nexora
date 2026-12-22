package com.nexora.mandi;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fetches once every evening. Like the simulated market it looks at what is stored instead of trusting a timer, because
 * free hosting may be asleep at that moment.
 */
@Component
class MandiUpdater {

    private final MandiFetchService fetches;
    private final MandiStore store;
    private final MandiProperties properties;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();

    MandiUpdater(MandiFetchService fetches, MandiStore store, MandiProperties properties, Clock clock) {
        this.fetches = fetches;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    /** On its own thread: a fetch takes a minute or more, and imports share the scheduler's only thread. */
    @Scheduled(initialDelayString = "${nexora.mandi.initial-delay:20s}", fixedDelayString = "${nexora.mandi.check-every:1m}")
    void check() {
        if (properties.enabled() && isDue() && running.compareAndSet(false, true)) {
            Thread.ofVirtual().name("mandi-fetch").start(() -> {
                try {
                    fetches.fetch();
                } finally {
                    running.set(false);
                }
            });
        }
    }

    boolean isDue() {
        Instant now = clock.instant();
        return !store.completedSince(lastUpdateTime(now)) && !store.triedSince(now.minus(properties.retryAfter()));
    }

    private Instant lastUpdateTime(Instant now) {
        ZonedDateTime today = now.atZone(properties.zone()).with(properties.updateAt());
        return (today.toInstant().isAfter(now) ? today.minusDays(1) : today).toInstant();
    }
}
