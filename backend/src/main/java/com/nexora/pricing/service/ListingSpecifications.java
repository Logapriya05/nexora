package com.nexora.pricing.service;

import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.MatchStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** WHERE clauses for listing search; each is added only when its filter is present. */
final class ListingSpecifications {

    private ListingSpecifications() {
    }

    static Specification<Listing> titleContains(String query) {
        String pattern = "%" + escapeLike(query.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, cq, cb) -> cb.or(
                cb.like(cb.lower(root.get("title")), pattern, '\\'),
                cb.like(cb.lower(root.get("brand")), pattern, '\\'));
    }

    static Specification<Listing> storeIs(Long storeId) {
        return (root, cq, cb) -> cb.equal(root.get("store").get("id"), storeId);
    }

    static Specification<Listing> productIs(Long productId) {
        return (root, cq, cb) -> cb.equal(root.get("canonicalProduct").get("id"), productId);
    }

    static Specification<Listing> matchStatusIs(MatchStatus status) {
        return (root, cq, cb) -> cb.equal(root.get("matchStatus"), status);
    }

    static Specification<Listing> availabilityIs(Availability availability) {
        return (root, cq, cb) -> cb.equal(root.get("availability"), availability);
    }

    static Specification<Listing> notDiscontinued() {
        return (root, cq, cb) -> cb.notEqual(root.get("availability"), Availability.DISCONTINUED);
    }

    static Specification<Listing> observedBetween(Instant fromInclusive, Instant toExclusive) {
        return (root, cq, cb) -> {
            var path = root.<Instant>get("lastObservedAt");
            if (fromInclusive == null) {
                return cb.lessThan(path, toExclusive);
            }
            if (toExclusive == null) {
                return cb.greaterThanOrEqualTo(path, fromInclusive);
            }
            return cb.and(cb.greaterThanOrEqualTo(path, fromInclusive), cb.lessThan(path, toExclusive));
        };
    }

    static Specification<Listing> priceAtLeast(BigDecimal min) {
        return (root, cq, cb) -> cb.greaterThanOrEqualTo(root.get("currentPrice"), min);
    }

    static Specification<Listing> priceAtMost(BigDecimal max) {
        return (root, cq, cb) -> cb.lessThanOrEqualTo(root.get("currentPrice"), max);
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
