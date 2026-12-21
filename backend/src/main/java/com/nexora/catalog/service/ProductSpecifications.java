package com.nexora.catalog.service;

import com.nexora.catalog.domain.CanonicalProduct;
import java.util.Collection;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Composable WHERE clauses built with the JPA Criteria API. Each filter is added only when
 * present, which avoids the "(:param IS NULL OR ...)" pattern and its poor query plans.
 * All values are bound parameters, so user input cannot inject SQL.
 */
final class ProductSpecifications {

    private ProductSpecifications() {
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

    /** Treat % and _ typed by the user as literal characters, not wildcards. */
    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
