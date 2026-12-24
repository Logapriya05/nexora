package com.nexora.storefront.service;

import com.nexora.catalog.domain.CanonicalProduct;
import com.nexora.catalog.domain.ProductAttribute;
import com.nexora.catalog.domain.ProductStatus;
import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.Listing;
import com.nexora.pricing.domain.MatchStatus;
import com.nexora.pricing.service.FreshnessPolicy;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;

/**
 * Composable WHERE clauses built with the JPA Criteria API. Each filter is added only when
 * present, which avoids the "(:param IS NULL OR ...)" pattern and its poor query plans.
 * All values are bound parameters, so user input cannot inject SQL.
 */
final class ProductSpecifications {

    private ProductSpecifications() {
    }

    /** Discontinued products stay in lists and histories but are not offered any more. */
    static Specification<CanonicalProduct> isActive() {
        return (root, cq, cb) -> cb.equal(root.get("status"), ProductStatus.ACTIVE);
    }

    /** Case-insensitive substring match on title, brand or model. */
    static Specification<CanonicalProduct> textContains(String query) {
        String pattern = "%" + escapeLike(query.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, cq, cb) -> cb.or(
                cb.like(cb.lower(root.get("normalizedTitle")), pattern, '\\'),
                cb.like(cb.lower(root.get("brand")), pattern, '\\'),
                cb.like(cb.lower(root.get("model")), pattern, '\\'));
    }

    static Specification<CanonicalProduct> brandEquals(String brand) {
        String value = brand.trim().toLowerCase(Locale.ROOT);
        return (root, cq, cb) -> cb.equal(cb.lower(root.get("brand")), value);
    }

    static Specification<CanonicalProduct> categoryIn(Collection<Long> categoryIds) {
        return (root, cq, cb) -> root.get("category").get("id").in(categoryIds);
    }

    static Specification<CanonicalProduct> hasAttribute(String key, String value) {
        return (root, cq, cb) -> {
            Subquery<Long> match = cq.subquery(Long.class);
            Root<ProductAttribute> attribute = match.from(ProductAttribute.class);
            match.select(attribute.get("product").get("id"))
                    .where(cb.equal(attribute.get("attributeKey"), key), cb.equal(attribute.get("normalizedValue"), value));
            return root.get("id").in(match);
        };
    }

    /** One matched offer satisfies every offer filter; see {@link ProductSearchCriteria}. */
    static Specification<CanonicalProduct> hasOffer(ProductSearchCriteria c, FreshnessPolicy freshness) {
        return (root, cq, cb) -> {
            Subquery<Integer> offer = cq.subquery(Integer.class);
            Root<Listing> listing = offer.from(Listing.class);
            List<Predicate> where = offerOf(root, listing, c.availability() == null ? Availability.IN_STOCK : c.availability(), cb);
            if (c.storeId() != null) {
                where.add(cb.equal(listing.get("store").get("id"), c.storeId()));
            }
            if (c.minPrice() != null) {
                where.add(cb.greaterThanOrEqualTo(listing.<BigDecimal>get("currentPrice"), c.minPrice()));
            }
            if (c.maxPrice() != null) {
                where.add(cb.lessThanOrEqualTo(listing.<BigDecimal>get("currentPrice"), c.maxPrice()));
            }
            if (c.freshness() != null) {
                var observedAt = listing.<Instant>get("lastObservedAt");
                switch (c.freshness()) {
                    case FRESH -> where.add(cb.greaterThanOrEqualTo(observedAt, freshness.freshCutoff()));
                    case AGING -> {
                        where.add(cb.lessThan(observedAt, freshness.freshCutoff()));
                        where.add(cb.greaterThanOrEqualTo(observedAt, freshness.staleCutoff()));
                    }
                    case STALE -> where.add(cb.lessThan(observedAt, freshness.staleCutoff()));
                }
            }
            return cb.exists(offer.select(cb.literal(1)).where(where.toArray(Predicate[]::new)));
        };
    }

    /** By the lowest matched in-stock price, as shown in the result. Products without one come last either way. */
    static Specification<CanonicalProduct> orderByLowestPrice(boolean ascending) {
        return (root, cq, cb) -> {
            if (cq.getResultType() != Long.class) { // the count query of the page needs no order
                Subquery<BigDecimal> lowest = cq.subquery(BigDecimal.class);
                Root<Listing> listing = lowest.from(Listing.class);
                lowest.select(cb.min(listing.<BigDecimal>get("currentPrice")))
                        .where(offerOf(root, listing, Availability.IN_STOCK, cb).toArray(Predicate[]::new));
                HibernateCriteriaBuilder hibernate = (HibernateCriteriaBuilder) cb;
                cq.orderBy(ascending ? hibernate.asc(lowest, false) : hibernate.desc(lowest, false), cb.asc(root.get("id")));
            }
            return null; // no condition
        };
    }

    private static List<Predicate> offerOf(Root<CanonicalProduct> product, Root<Listing> listing,
                                           Availability availability, CriteriaBuilder cb) {
        return new ArrayList<>(List.of(cb.equal(listing.get("canonicalProduct"), product),
                cb.equal(listing.get("matchStatus"), MatchStatus.MATCHED), cb.equal(listing.get("availability"), availability)));
    }

    /** Treat % and _ typed by the user as literal characters, not wildcards. */
    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
