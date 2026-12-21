package com.nexora.ingestion.service;

import com.nexora.pricing.domain.ListingSnapshot;
import java.time.Instant;

/** A validated, normalized source record, ready for the idempotent write. */
public record NormalizedListing(
        int rowNumber,
        String externalId,
        String storeName,
        String storeRegion,
        Instant sourceUpdatedAt,
        ListingSnapshot snapshot) {
}
