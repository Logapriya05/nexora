package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.util.List;

/**
 * Mandatory order-level charges of one store. A null threshold means delivery is never free;
 * a null minimum means any order size is accepted. rulesOnRecord=false marks a store with no
 * stored rules, priced with zero order-level charges (and said so in the explanation).
 */
public record StoreTerms(long storeId, String storeName, BigDecimal deliveryFee, BigDecimal freeDeliveryThreshold,
                         BigDecimal orderFee, BigDecimal minOrderValue, List<Coupon> coupons, boolean rulesOnRecord) {

    public StoreTerms {
        coupons = List.copyOf(coupons);
    }

    public static StoreTerms noRules(long storeId, String storeName) {
        return new StoreTerms(storeId, storeName, BigDecimal.ZERO.setScale(2), null, BigDecimal.ZERO.setScale(2),
                null, List.of(), false);
    }
}
