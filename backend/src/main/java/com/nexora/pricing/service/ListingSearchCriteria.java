package com.nexora.pricing.service;

import com.nexora.pricing.domain.Availability;
import com.nexora.pricing.domain.MatchStatus;
import java.math.BigDecimal;

/** Optional listing filters; null means "no filter". */
public record ListingSearchCriteria(
        String query,
        Long storeId,
        Long productId,
        MatchStatus matchStatus,
        Availability availability,
        Freshness freshness,
        BigDecimal minPrice,
        BigDecimal maxPrice) {
}
