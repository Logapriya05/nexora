package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/** A store-wide coupon on the item subtotal. */
public record Coupon(String code, DiscountType type, BigDecimal value, BigDecimal maxDiscount,
                     BigDecimal minSubtotal, Instant validFrom, Instant validTo, boolean active) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Result of checking one coupon against one order. discount is zero when not eligible. */
    public record Check(Coupon coupon, boolean eligible, BigDecimal discount, String reason) {
    }

    /**
     * Applies the eligibility rules: active, inside its validity window (valid_from inclusive,
     * valid_to exclusive) and item subtotal at or above min_subtotal. A percentage is rounded
     * HALF_UP to paise exactly once; the discount never exceeds max_discount or the subtotal.
     */
    public Check check(BigDecimal itemSubtotal, Instant now) {
        if (!active) {
            return new Check(this, false, BigDecimal.ZERO.setScale(2), code + " is not active");
        }
        if (now.isBefore(validFrom) || !now.isBefore(validTo)) {
            return new Check(this, false, BigDecimal.ZERO.setScale(2),
                    code + " is valid only from " + validFrom + " to " + validTo);
        }
        if (itemSubtotal.compareTo(minSubtotal) < 0) {
            return new Check(this, false, BigDecimal.ZERO.setScale(2),
                    code + " needs an item subtotal of at least " + Money.format(minSubtotal)
                            + " (short by " + Money.format(minSubtotal.subtract(itemSubtotal)) + ")");
        }
        BigDecimal discount = type == DiscountType.FLAT
                ? value
                : itemSubtotal.multiply(value).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        if (maxDiscount != null && discount.compareTo(maxDiscount) > 0) {
            discount = maxDiscount;
        }
        if (discount.compareTo(itemSubtotal) > 0) {
            discount = itemSubtotal;
        }
        String what = type == DiscountType.FLAT ? Money.format(value) + " off"
                : value.stripTrailingZeros().toPlainString() + "% off"
                        + (maxDiscount != null ? " (max " + Money.format(maxDiscount) + ")" : "");
        return new Check(this, true, discount.setScale(2, RoundingMode.UNNECESSARY), code + ": " + what);
    }
}
