package com.nexora.storefront.service;

import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.util.Map;

/**
 * Optional filters for product search. Null, blank or empty means "no filter".
 *
 * <p>storeId, prices, availability and freshness describe an offer: one matched offer must satisfy all of them.
 * Unless availability is given, only in-stock offers count, because that is the price the result shows.
 *
 * @param attributes identity attributes the product must have, e.g. storage_gb = 128
 */
public record ProductSearchCriteria(String query, String categorySlug, String brand, Map<String, String> attributes,
                                    Long storeId, BigDecimal minPrice, BigDecimal maxPrice, Availability availability,
                                    Freshness freshness) {

    boolean filtersOffers() {
        return storeId != null || minPrice != null || maxPrice != null || availability != null || freshness != null;
    }
}
