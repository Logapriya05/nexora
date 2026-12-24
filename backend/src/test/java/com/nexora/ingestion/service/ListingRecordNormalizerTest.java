package com.nexora.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.ingestion.adapter.SourceRecord;
import com.nexora.ingestion.service.ListingRecordNormalizer.Accepted;
import com.nexora.ingestion.service.ListingRecordNormalizer.Rejected;
import com.nexora.pricing.domain.Availability;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ListingRecordNormalizerTest {

    private final ListingRecordNormalizer normalizer = new ListingRecordNormalizer(Set.of("INR"), Duration.ofMinutes(5),
            Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC));

    private static Map<String, String> validRow() {
        Map<String, String> m = new HashMap<>();
        m.put("external_id", "A-1");
        m.put("store_name", "  Metro   Mart ");
        m.put("title", "Novatek X2 (Black, 128 GB)");
        m.put("brand", "Novatek");
        m.put("price", "₹22,899.5");
        m.put("currency", "inr");
        m.put("availability", "in stock");
        m.put("observed_at", "2026-12-21T11:30:00+05:30");
        return m;
    }

    private ListingRecordNormalizer.Result normalize(Map<String, String> fields) {
        return normalizer.normalize(new SourceRecord(2, fields.get("external_id"), fields, null));
    }

    @Test
    void normalizesAValidRow() {
        NormalizedListing n = ((Accepted) normalize(validRow())).listing();
        assertThat(n.storeName()).isEqualTo("Metro Mart");
        assertThat(n.storeRegion()).isEqualTo("Unspecified");
        assertThat(n.snapshot().price()).isEqualByComparingTo("22899.50");
        assertThat(n.snapshot().price().scale()).isEqualTo(2);
        assertThat(n.snapshot().shippingCost()).isEqualByComparingTo("0.00");
        assertThat(n.snapshot().currency()).isEqualTo("INR");
        assertThat(n.snapshot().availability()).isEqualTo(Availability.IN_STOCK);
        assertThat(n.snapshot().observedAt()).isEqualTo(Instant.parse("2026-12-21T06:00:00Z"));
        assertThat(n.snapshot().identityAttributes()).containsEntry("storage_gb", "128").containsEntry("color", "black");
    }

    @Test
    void reportsEveryProblemInTheRow() {
        Map<String, String> row = validRow();
        row.put("price", "-1");
        row.put("currency", "USD");
        row.remove("title");
        row.put("observed_at", "2026-12-21 10:00");
        Rejected r = (Rejected) normalize(row);
        assertThat(r.errors()).extracting(RowError::code)
                .containsExactlyInAnyOrder("INVALID_AMOUNT", "UNSUPPORTED_CURRENCY", "MISSING_FIELD", "INVALID_TIMESTAMP");
        assertThat(r.errors()).noneMatch(RowError::retryable);
    }

    @Test
    void neverRoundsAPriceSilently() {
        assertThat(ListingRecordNormalizer.parseAmount("10.999")).isNull();
        assertThat(ListingRecordNormalizer.parseAmount("1,299")).isEqualByComparingTo("1299.00");
        assertThat(ListingRecordNormalizer.parseAmount("Rs. 49")).isEqualByComparingTo("49.00");
        assertThat(ListingRecordNormalizer.parseAmount("12e3")).isNull();
    }

    @Test
    void rejectsFutureTimestampsAndNonHttpUrls() {
        Map<String, String> row = validRow();
        row.put("observed_at", "2026-12-22T00:00:00Z");
        row.put("url", "javascript:alert(1)");
        assertThat(((Rejected) normalize(row)).errors()).extracting(RowError::code)
                .containsExactlyInAnyOrder("FUTURE_TIMESTAMP", "INVALID_URL");
    }

    @Test
    void conflictingStorageColumnIsRejected() {
        Map<String, String> row = validRow();
        row.put("storage", "256GB");
        assertThat(((Rejected) normalize(row)).errors()).extracting(RowError::code).containsExactly("ATTRIBUTE_CONFLICT");
    }

    @Test
    void malformedRowIsRejected() {
        ListingRecordNormalizer.Result r = normalizer.normalize(new SourceRecord(7, "A-9", Map.of(), "expected 8 fields"));
        assertThat(((Rejected) r).errors()).extracting(RowError::code).containsExactly("MALFORMED_ROW");
    }

    @Test
    void readsABarcodeAndRefusesAMistypedOne() {
        Map<String, String> row = validRow();
        row.put("barcode", "9520123456788");
        assertThat(((Accepted) normalize(row)).listing().snapshot().barcode()).isEqualTo("09520123456788");
        row.put("barcode", "9.52E+12");
        assertThat(((Rejected) normalize(row)).errors()).singleElement()
                .satisfies(e -> assertThat(e.code()).isEqualTo("INVALID_BARCODE"));
    }
}
