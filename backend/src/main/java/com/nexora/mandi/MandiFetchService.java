package com.nexora.mandi;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Reads the whole feed, drops what cannot be right and saves the rest in one step. */
@Service
class MandiFetchService {

    private static final Logger log = LoggerFactory.getLogger(MandiFetchService.class);
    /** Far above the usual 17,000 rows; stops a source that never ends. */
    private static final int MAX_ROWS = 100_000;
    private static final int EXTRA_READS = 2;

    private final MandiClient client;
    private final MandiStore store;
    private final MandiProperties properties;
    private final Clock clock;

    MandiFetchService(MandiClient client, MandiStore store, MandiProperties properties, Clock clock) {
        this.client = client;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    /** What the source sent, each row once. */
    private static final class Feed {
        private final Map<MandiPrice.Key, MandiPrice> accepted = new LinkedHashMap<>();
        private final Set<MandiClient.Row> rejected = new HashSet<>();
        /** Rows of the last complete read, repeated ones included. */
        private int received;

        private int distinct() {
            return accepted.size() + rejected.size();
        }

        /**
         * The source has no fixed order. When it changes between two pages, a row that moves to a later page arrives twice,
         * and another one takes its place unseen. So repeated rows are the sign of missing ones.
         */
        private boolean mayBeIncomplete() {
            return distinct() < received;
        }
    }

    /** @return whether the prices were saved; the reason of a failure is in mandi_fetches */
    boolean fetch() {
        long fetchId = store.started(clock.instant());
        try {
            LocalDate today = LocalDate.now(clock.withZone(properties.zone()));
            Feed feed = new Feed();
            readOnce(feed, today);
            for (int extra = 0; extra < EXTRA_READS && feed.mayBeIncomplete(); extra++) {
                int before = feed.distinct();
                if (!readAgain(feed, today) || feed.distinct() == before) {
                    break;
                }
            }
            Map<MandiPrice.Key, MandiPrice> accepted = feed.accepted;
            int received = feed.received;
            int rejected = feed.rejected.size();
            if (accepted.isEmpty()) {
                throw new MandiFetchException("data.gov.in sent no usable prices (" + received + " rows)");
            }
            store.save(new ArrayList<>(accepted.values()), today.minusDays(properties.keepDays()));
            store.completed(fetchId, clock.instant(), received, accepted.size(), rejected);
            log.info("Mandi prices: {} rows read, {} saved, {} rejected", received, accepted.size(), rejected);
            return true;
        } catch (MandiFetchException e) {
            store.failed(fetchId, clock.instant(), e.getMessage());
            log.warn("Mandi prices were not updated: {}", e.getMessage());
        } catch (RuntimeException e) {
            store.failed(fetchId, clock.instant(), "unexpected error (" + e.getClass().getSimpleName() + ")");
            log.error("Mandi prices were not updated", e);
        }
        return false;
    }

    private void readOnce(Feed feed, LocalDate today) {
        int received = 0;
        MandiClient.Page page;
        do {
            page = client.fetch(received);
            for (MandiClient.Row row : page.records()) {
                MandiPrice.from(row, today, properties)
                        .ifPresentOrElse(price -> feed.accepted.put(price.key(), price), () -> feed.rejected.add(row));
            }
            received += page.records().size();
        } while (!page.records().isEmpty() && received < page.total() && received < MAX_ROWS);
        feed.received = received;
    }

    /** What is there already is worth saving, so a failure only ends the search for missing rows. */
    private boolean readAgain(Feed feed, LocalDate today) {
        log.info("Mandi prices: {} rows read, but only {} different ones; reading again", feed.received, feed.distinct());
        try {
            readOnce(feed, today);
            return true;
        } catch (MandiFetchException e) {
            log.warn("Mandi prices could not be read again: {}", e.getMessage());
            return false;
        }
    }
}
