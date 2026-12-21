package com.nexora.ingestion.service;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The idempotency rule for one incoming price observation, as a pure function.
 * The (listing, observed_at) pair identifies an observation, so replaying a file
 * is a no-op and rows may arrive in any order without corrupting the current price.
 */
public final class ObservationPolicy {

    public enum Action {
        /** First time this (source, external id) is seen. */
        CREATE_LISTING,
        /** Newer than (or as new as) the current price: store it and move the current-price projection. */
        UPDATE_CURRENT,
        /** Older than the current price (late row): store it in history only. */
        HISTORY_ONLY,
        /** Same listing, same instant, same price: already stored, nothing to do. */
        SKIP_DUPLICATE,
        /** Same listing and instant but a different price: the source contradicts itself. */
        REJECT_CONFLICT
    }

    private ObservationPolicy() {
    }

    /**
     * @param listingLastObservedAt null when the listing does not exist yet
     * @param storedPriceAtSameInstant price already stored for this listing at incomingObservedAt, or null
     */
    public static Action decide(Instant listingLastObservedAt, BigDecimal storedPriceAtSameInstant,
                                BigDecimal incomingPrice, Instant incomingObservedAt) {
        if (listingLastObservedAt == null) {
            return Action.CREATE_LISTING;
        }
        if (storedPriceAtSameInstant != null) {
            // compareTo, not equals: 10.0 and 10.00 are the same amount.
            return storedPriceAtSameInstant.compareTo(incomingPrice) == 0 ? Action.SKIP_DUPLICATE : Action.REJECT_CONFLICT;
        }
        return incomingObservedAt.isBefore(listingLastObservedAt) ? Action.HISTORY_ONLY : Action.UPDATE_CURRENT;
    }
}
