package com.nexora.pricing.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** All range queries are served by the unique (listing_id, observed_at) index. */
public interface PriceObservationRepository extends JpaRepository<PriceObservation, Long> {

    Optional<PriceObservation> findByListingIdAndObservedAt(Long listingId, Instant observedAt);

    long countByListingIdInAndObservedAtBetween(Collection<Long> listingIds, Instant from, Instant to);

    List<PriceObservation> findByListingIdInAndObservedAtBetweenOrderByObservedAtAsc(Collection<Long> listingIds, Instant from, Instant to);
}
