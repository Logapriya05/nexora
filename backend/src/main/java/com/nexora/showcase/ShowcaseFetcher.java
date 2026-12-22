package com.nexora.showcase;

import com.nexora.ingestion.adapter.SourceFetcher;
import com.nexora.ingestion.adapter.SourceRecord;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Today's simulated prices as a source, so they take the same way as any seller's: validation, matching, history, alerts. */
@Component
@ConditionalOnProperty("nexora.showcase.enabled")
class ShowcaseFetcher implements SourceFetcher {

    static final String KEY = "showcase";

    private final ShowcaseCatalog catalog = ShowcaseCatalog.load();
    private final ShowcaseCalendar calendar;

    ShowcaseFetcher(ShowcaseProperties properties, Clock clock) {
        this.calendar = new ShowcaseCalendar(properties, clock);
    }

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public Page fetch(int page) {
        LocalDate day = calendar.today();
        List<SourceRecord> records = new ArrayList<>();
        for (ShowcaseCatalog.Offer offer : catalog.offers()) {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("external_id", offer.externalId());
            fields.put("store_name", offer.store());
            fields.put("store_region", ShowcaseSetup.REGION);
            fields.put("title", offer.title());
            fields.put("brand", offer.product().brand());
            fields.put("model", offer.product().model());
            fields.put("price", ShowcaseMarket.price(offer, day).toPlainString());
            fields.put("currency", "INR");
            fields.put("availability", ShowcaseMarket.inStock(offer, day) ? "IN_STOCK" : "OUT_OF_STOCK");
            fields.put("observed_at", calendar.observedAt(day).toString());
            records.add(new SourceRecord(records.size() + 1, offer.externalId(), fields, null));
        }
        return new Page(records, true);
    }
}
