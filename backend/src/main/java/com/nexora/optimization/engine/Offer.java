package com.nexora.optimization.engine;

import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One purchasable offer: a matched, in-stock listing in the list's currency.
 * unitShipping is the item-level shipping the source reports for one unit.
 */
public record Offer(long listingId, long storeId, String storeName, long productId, String title,
                    BigDecimal unitPrice, BigDecimal unitShipping, Freshness freshness, Instant observedAt,
                    boolean synthetic) {

    /** Price plus item-level shipping for one unit. Order-level charges are not included. */
    public BigDecimal unitItemCost() {
        return unitPrice.add(unitShipping);
    }
}
