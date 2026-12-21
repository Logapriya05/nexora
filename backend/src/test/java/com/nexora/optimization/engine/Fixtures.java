package com.nexora.optimization.engine;

import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

final class Fixtures {

    static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    private Fixtures() {
    }

    static BigDecimal inr(String amount) {
        return new BigDecimal(amount);
    }

    static Offer offer(long listingId, long storeId, long productId, String price, String shipping) {
        return new Offer(listingId, storeId, "Store " + storeId, productId, "Listing " + listingId, inr(price),
                inr(shipping), Freshness.FRESH, NOW, true);
    }

    static Demand demand(long productId, int quantity) {
        return new Demand(productId, "Product " + productId, quantity);
    }

    static StoreTerms terms(long storeId, String delivery, String freeFrom, String fee, String minOrder,
                            Coupon... coupons) {
        return new StoreTerms(storeId, "Store " + storeId, inr(delivery), freeFrom == null ? null : inr(freeFrom),
                inr(fee), minOrder == null ? null : inr(minOrder), List.of(coupons), true);
    }

    static Coupon flat(String code, String value, String minSubtotal) {
        return new Coupon(code, DiscountType.FLAT, inr(value), null, inr(minSubtotal),
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"), true);
    }

    static Coupon percent(String code, String value, String max, String minSubtotal) {
        return new Coupon(code, DiscountType.PERCENT, inr(value), max == null ? null : inr(max), inr(minSubtotal),
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"), true);
    }
}
