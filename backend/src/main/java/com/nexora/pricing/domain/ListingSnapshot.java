package com.nexora.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/** The listing as one source row describes it at one point in time. */
public record ListingSnapshot(
        String title,
        String url,
        String brand,
        String model,
        String barcode,
        Map<String, String> identityAttributes,
        Availability availability,
        String currency,
        BigDecimal price,
        BigDecimal shippingCost,
        Instant observedAt) {
}
