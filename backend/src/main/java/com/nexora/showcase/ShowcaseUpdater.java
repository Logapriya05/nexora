package com.nexora.showcase;

import com.nexora.ingestion.service.IngestionService;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the simulated market up to date. Looks at what is stored instead of relying on a clock time, because free hosting
 * may be asleep at the moment of the update: whatever is missing is added when the application runs again.
 */
@Component
@ConditionalOnProperty("nexora.showcase.enabled")
class ShowcaseUpdater {

    private static final Logger log = LoggerFactory.getLogger(ShowcaseUpdater.class);
    private static final Duration RETRY_AFTER = Duration.ofMinutes(10);

    private final ShowcaseSetup setup;
    private final IngestionService ingestion;
    private final ShowcaseCalendar calendar;
    private final int historyDays;
    private final Clock clock;
    private ShowcaseCatalog catalog;
    private long sourceId;
    private LocalDate completed;

    ShowcaseUpdater(ShowcaseSetup setup, IngestionService ingestion, ShowcaseProperties properties, Clock clock) {
        this.setup = setup;
        this.ingestion = ingestion;
        this.calendar = new ShowcaseCalendar(properties, clock);
        this.historyDays = properties.historyDays();
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${nexora.showcase.initial-delay:3s}", fixedDelayString = "${nexora.showcase.check-every:30s}")
    void update() {
        if (catalog == null) {
            ShowcaseCatalog loaded = ShowcaseCatalog.load();
            sourceId = setup.prepare(loaded);
            catalog = loaded;
        }
        LocalDate today = calendar.today();
        if (today.equals(completed)) {
            return;
        }
        if (!setup.hasPricesOf(sourceId, calendar.observedAt(today))) {
            if (!setup.triedSince(sourceId, clock.instant().minus(RETRY_AFTER))) {
                ingestion.queueScheduledFetch(sourceId);
            }
            return; // the import worker is next; the past follows on a later run
        }
        int added = setup.fillHistory(sourceId, catalog, calendar, today, historyDays);
        completed = today;
        log.info("Simulated prices of {} are complete; {} past prices added", today, added);
    }
}
