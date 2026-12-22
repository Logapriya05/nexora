package com.nexora.pricing.domain;

import java.math.BigDecimal;

/**
 * Aggregate of in-stock matched offers for one product.
 * currency uses max() only to satisfy GROUP BY; Day 1 data is single-currency (INR).
 */
public record OfferSummary(Long productId, long inStockOfferCount, BigDecimal lowestPrice, BigDecimal highestPrice,
                           String currency) {
}
