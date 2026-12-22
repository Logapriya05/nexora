package com.nexora.mandi;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Reads the whole feed, drops what cannot be right and saves the rest in one step. */
@Service
class MandiFetchService {

    private static final Logger log = LoggerFactory.getLogger(MandiFetchService.class);
    /** Far above the usual 17,000 rows; stops a source that never ends. */
    private static final int MAX_ROWS = 100_000;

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

    /** @return whether the prices were saved; the reason of a failure is in mandi_fetches */
    boolean fetch() {
        long fetchId = store.started(clock.instant());
        try {
            LocalDate today = LocalDate.now(clock.withZone(properties.zone()));
            Map<MandiPrice.Key, MandiPrice> accepted = new LinkedHashMap<>();
            int received = 0;
            int rejected = 0;
            MandiClient.Page page;
            do {
                page = client.fetch(received);
                for (MandiClient.Row row : page.records()) {
                    var price = MandiPrice.from(row, today, properties);
                    price.ifPresent(p -> accepted.put(p.key(), p));
                    rejected += price.isPresent() ? 0 : 1;
                }
                received += page.records().size();
            } while (!page.records().isEmpty() && received < page.total() && received < MAX_ROWS);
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
}
