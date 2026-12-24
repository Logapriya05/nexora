package com.nexora.ingestion.service;

import com.nexora.alerts.service.AlertEvaluator;
import com.nexora.matching.service.MatchingService;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.ListingRepository;
import com.nexora.pricing.domain.ListingSnapshot;
import com.nexora.pricing.domain.PriceObservation;
import com.nexora.pricing.domain.PriceObservationRepository;
import com.nexora.source.domain.Source;
import com.nexora.source.domain.SourceProduct;
import com.nexora.source.domain.SourceProductRepository;
import com.nexora.source.domain.SourceRepository;
import com.nexora.source.domain.Store;
import com.nexora.source.domain.StoreRepository;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ingestion stages 5 to 7 for one normalized record, in ONE transaction: deduplicate on
 * (source, external id), upsert the listing, append the price observation, match, and notify price alerts.
 * If anything fails, none of it is committed and only this row is reported as failed. Alerts are the exception: the
 * caller writes the row again without them, because a valid price must not be lost over a notification.
 */
@Component
class ListingImportWriter {

    record Outcome(boolean listingCreated, boolean observationCreated) {
    }

    /** The row itself was fine, but notifying about it failed. */
    static final class AlertFailedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final transient Set<Long> productIds;

        AlertFailedException(Set<Long> productIds, RuntimeException cause) {
            super(cause);
            this.productIds = productIds;
        }

        Set<Long> productIds() {
            return productIds;
        }
    }

    private final SourceRepository sources;
    private final SourceProductRepository sourceProducts;
    private final StoreRepository stores;
    private final ListingRepository listings;
    private final PriceObservationRepository observations;
    private final MatchingService matching;
    private final AlertEvaluator alerts;

    ListingImportWriter(SourceRepository sources, SourceProductRepository sourceProducts, StoreRepository stores,
                        ListingRepository listings, PriceObservationRepository observations,
                        MatchingService matching, AlertEvaluator alerts) {
        this.sources = sources;
        this.sourceProducts = sourceProducts;
        this.stores = stores;
        this.listings = listings;
        this.observations = observations;
        this.matching = matching;
        this.alerts = alerts;
    }

    /**
     * @param origin how the record arrived ("csv", a fetcher key), kept as provenance
     * @param withAlerts false: save the price and leave the alerts to the product's next price change
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome write(long jobId, long sourceId, String origin, NormalizedListing record, boolean withAlerts) {
        Source source = sources.getReferenceById(sourceId);
        ListingSnapshot snapshot = record.snapshot();
        // Both rows stay locked until the commit. Otherwise two imports could decide on the same old state, and the older
        // price could be written last.
        SourceProduct sourceProduct = sourceProducts
                .findForUpdate(sourceId, record.externalId())
                .orElseGet(() -> sourceProducts.save(
                        new SourceProduct(source, record.externalId(), snapshot.observedAt())));
        Listing listing = sourceProduct.getId() == null ? null
                : listings.findBySourceProductIdForUpdate(sourceProduct.getId()).orElse(null);

        BigDecimal storedPrice = listing == null ? null
                : observations.findByListingIdAndObservedAt(listing.getId(), snapshot.observedAt())
                        .map(PriceObservation::getPrice).orElse(null);
        ObservationPolicy.Action action = ObservationPolicy.decide(
                listing == null ? null : listing.getLastObservedAt(), storedPrice, snapshot.price(),
                snapshot.observedAt());

        if (action == ObservationPolicy.Action.SKIP_DUPLICATE) {
            return new Outcome(false, false);
        }
        if (action == ObservationPolicy.Action.REJECT_CONFLICT) {
            throw new RowRejectedException(RowError.permanent("OBSERVATION_CONFLICT",
                    "an observation at " + snapshot.observedAt() + " is already stored with price "
                            + storedPrice + ", not " + snapshot.price()));
        }
        if (listing != null && !listing.getCurrency().equals(snapshot.currency())) {
            throw new RowRejectedException(RowError.permanent("CURRENCY_CHANGED",
                    "listing is priced in " + listing.getCurrency() + ", row uses " + snapshot.currency()));
        }

        Set<Long> affectedProducts = new HashSet<>();
        addProduct(affectedProducts, listing); // before: matching may move the listing to another product
        boolean rematch;
        if (action == ObservationPolicy.Action.CREATE_LISTING) {
            listing = listings.save(new Listing(sourceProduct, store(source, record), snapshot));
            rematch = true;
        } else if (action == ObservationPolicy.Action.UPDATE_CURRENT) {
            rematch = listing.applyNewerObservation(store(source, record), snapshot);
        } else {
            rematch = false; // HISTORY_ONLY: a late row never changes the current state
        }
        observations.save(new PriceObservation(listing, snapshot.price(), snapshot.currency(),
                snapshot.observedAt(), jobId));
        sourceProduct.recordSeen(snapshot.observedAt(), record.sourceUpdatedAt(), jobId,
                origin + ":job/" + jobId + "/line/" + record.rowNumber());
        if (rematch) {
            matching.matchAutomatically(listing);
        }
        if (withAlerts && action != ObservationPolicy.Action.HISTORY_ONLY) {
            addProduct(affectedProducts, listing);
            try {
                alerts.offersChanged(affectedProducts);
            } catch (RuntimeException e) {
                throw new AlertFailedException(affectedProducts, e);
            }
        }
        return new Outcome(action == ObservationPolicy.Action.CREATE_LISTING, true);
    }

    private static void addProduct(Set<Long> productIds, Listing listing) {
        if (listing != null && listing.getCanonicalProduct() != null) {
            productIds.add(listing.getCanonicalProduct().getId());
        }
    }

    private Store store(Source source, NormalizedListing record) {
        return stores.findBySourceIdAndName(source.getId(), record.storeName())
                .orElseGet(() -> stores.save(new Store(source, record.storeName(), record.storeRegion())));
    }
}
