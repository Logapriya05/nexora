package com.nexora.ingestion.service;

import com.nexora.ingestion.adapter.SourceRecord;
import com.nexora.normalization.Barcode;
import com.nexora.normalization.ProductNormalizer.AttributeExtraction;
import com.nexora.normalization.ProductNormalizer;
import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.ListingSnapshot;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validation and normalization of one source record (ingestion stages 3 and 4).
 * Collects every problem in the row instead of stopping at the first, so one report
 * tells the user everything to fix. Never rounds or guesses a value silently.
 */
public final class ListingRecordNormalizer {

    /** Up to 10 integer digits and 2 decimals: fits NUMERIC(12,2). */
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,10}(\\.\\d{1,2})?");
    private static final Pattern CURRENCY_SYMBOLS = Pattern.compile("^(₹|rs\\.?|inr)\\s*", Pattern.CASE_INSENSITIVE);
    private static final Map<String, Availability> AVAILABILITY = Map.of(
            "in_stock", Availability.IN_STOCK, "instock", Availability.IN_STOCK, "available", Availability.IN_STOCK,
            "out_of_stock", Availability.OUT_OF_STOCK, "outofstock", Availability.OUT_OF_STOCK,
            "sold_out", Availability.OUT_OF_STOCK, "discontinued", Availability.DISCONTINUED);

    public sealed interface Result permits Accepted, Rejected {
    }

    public record Accepted(NormalizedListing listing) implements Result {
    }

    public record Rejected(List<RowError> errors) implements Result {
    }

    private final Set<String> allowedCurrencies;
    private final Duration maxClockSkew;
    private final Clock clock;

    public ListingRecordNormalizer(Set<String> allowedCurrencies, Duration maxClockSkew, Clock clock) {
        this.allowedCurrencies = Set.copyOf(allowedCurrencies);
        this.maxClockSkew = maxClockSkew;
        this.clock = clock;
    }

    public Result normalize(SourceRecord record) {
        if (record.parseError() != null) {
            return new Rejected(List.of(RowError.permanent("MALFORMED_ROW", record.parseError())));
        }
        List<RowError> errors = new ArrayList<>();
        String externalId = text(record, "external_id", 200, true, errors);
        String storeName = text(record, "store_name", 120, true, errors);
        String storeRegion = text(record, "store_region", 60, false, errors);
        String title = text(record, "title", 300, true, errors);
        String brand = text(record, "brand", 120, true, errors);
        String model = text(record, "model", 120, false, errors);
        String barcode = barcode(record, errors);
        BigDecimal price = amount(record, "price", true, errors);
        BigDecimal shipping = amount(record, "shipping_cost", false, errors);
        String currency = currency(record, errors);
        Availability availability = availability(record, errors);
        String url = url(record, errors);
        Instant observedAt = instant(record, "observed_at", true, errors);
        Instant sourceUpdatedAt = instant(record, "source_updated_at", false, errors);

        Map<String, String> attributes = Map.of();
        if (title != null) {
            AttributeExtraction extraction = ProductNormalizer.extractAttributes(title, brand,
                    record.field("storage"), record.field("color"), record.field("size"));
            extraction.conflicts().forEach(c -> errors.add(RowError.permanent("ATTRIBUTE_CONFLICT", c)));
            attributes = extraction.attributes();
        }
        if (!errors.isEmpty()) {
            return new Rejected(errors);
        }
        ListingSnapshot snapshot = new ListingSnapshot(title, url, brand, model, barcode, attributes, availability, currency,
                price, shipping == null ? new BigDecimal("0.00") : shipping, observedAt);
        return new Accepted(new NormalizedListing(record.rowNumber(), externalId, storeName,
                storeRegion == null ? "Unspecified" : storeRegion, sourceUpdatedAt, snapshot));
    }

    private static String text(SourceRecord r, String field, int maxLength, boolean required, List<RowError> errors) {
        String value = ProductNormalizer.cleanDisplayText(r.field(field));
        if (value == null) {
            if (required) {
                errors.add(RowError.permanent("MISSING_FIELD", field + " is required"));
            }
            return null;
        }
        if (value.length() > maxLength) {
            errors.add(RowError.permanent("FIELD_TOO_LONG", field + " is longer than " + maxLength + " characters"));
            return null;
        }
        return value;
    }

    /** Accepts "1299", "1299.5", "1,299.00", "₹1,299". Rejects negatives and more than 2 decimals. */
    static BigDecimal parseAmount(String raw) {
        String s = CURRENCY_SYMBOLS.matcher(raw.trim()).replaceFirst("").replace(",", "").replace(" ", "");
        if (!AMOUNT.matcher(s).matches()) {
            return null;
        }
        return new BigDecimal(s).setScale(2); // exact: at most 2 decimals already
    }

    private static BigDecimal amount(SourceRecord r, String field, boolean required, List<RowError> errors) {
        String raw = r.field(field);
        if (raw == null) {
            if (required) {
                errors.add(RowError.permanent("MISSING_FIELD", field + " is required"));
            }
            return null;
        }
        BigDecimal value = parseAmount(raw);
        if (value == null) {
            errors.add(RowError.permanent("INVALID_AMOUNT",
                    field + " '" + raw + "' must be a non-negative amount with at most 2 decimals"));
        }
        return value;
    }

    private String currency(SourceRecord r, List<RowError> errors) {
        String raw = r.field("currency");
        if (raw == null) {
            errors.add(RowError.permanent("MISSING_FIELD", "currency is required"));
            return null;
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        if (!allowedCurrencies.contains(code)) {
            errors.add(RowError.permanent("UNSUPPORTED_CURRENCY",
                    "currency '" + raw + "' is not supported; allowed: " + String.join(", ", allowedCurrencies)));
            return null;
        }
        return code;
    }

    private static Availability availability(SourceRecord r, List<RowError> errors) {
        String raw = r.field("availability");
        if (raw == null) {
            errors.add(RowError.permanent("MISSING_FIELD", "availability is required"));
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
        Availability value = AVAILABILITY.get(key);
        if (value == null) {
            errors.add(RowError.permanent("INVALID_AVAILABILITY",
                    "availability '" + raw + "' must be IN_STOCK, OUT_OF_STOCK or DISCONTINUED"));
        }
        return value;
    }

    private static String barcode(SourceRecord r, List<RowError> errors) {
        String raw = r.field("barcode");
        if (raw == null) {
            return null;
        }
        Barcode.Parsed parsed = Barcode.parse(raw);
        if (!parsed.valid()) {
            errors.add(RowError.permanent("INVALID_BARCODE", "barcode '" + raw + "' must be a GTIN of 8, 12, 13 or 14 digits"
                    + " whose last digit fits; a spreadsheet may have shortened it, so format the column as text"));
        }
        return parsed.gtin();
    }

    private static String url(SourceRecord r, List<RowError> errors) {
        String raw = r.field("url");
        if (raw == null) {
            return null;
        }
        try {
            URI uri = URI.create(raw.trim());
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null && raw.length() <= 1000) {
                return uri.toString();
            }
        } catch (IllegalArgumentException e) {
            // fall through to the error below
        }
        errors.add(RowError.permanent("INVALID_URL", "url must be an absolute http(s) URL of at most 1000 characters"));
        return null;
    }

    /**
     * observed_at is required: deriving it from the upload time would give every re-import a new
     * timestamp and therefore a duplicate price observation. ISO-8601 with an offset, e.g.
     * 2026-12-20T10:15:00Z or 2026-12-20T15:45:00+05:30.
     */
    private Instant instant(SourceRecord r, String field, boolean required, List<RowError> errors) {
        String raw = r.field(field);
        if (raw == null) {
            if (required) {
                errors.add(RowError.permanent("MISSING_FIELD", field + " is required"));
            }
            return null;
        }
        Instant value;
        try {
            value = OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (DateTimeParseException e) {
            errors.add(RowError.permanent("INVALID_TIMESTAMP",
                    field + " '" + raw + "' must be ISO-8601 with an offset, e.g. 2026-12-20T10:15:00Z"));
            return null;
        }
        if (value.isAfter(clock.instant().plus(maxClockSkew))) {
            errors.add(RowError.permanent("FUTURE_TIMESTAMP", field + " " + raw + " is in the future"));
            return null;
        }
        return value;
    }
}
