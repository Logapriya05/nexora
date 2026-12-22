package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * A coupon on the item subtotal of a store order.
 *
 * @param productIds the products it is limited to; empty: the whole order
 */
public record Coupon(String code, DiscountType type, BigDecimal value, BigDecimal maxDiscount,
                     BigDecimal minSubtotal, Instant validFrom, Instant validTo, boolean active, Set<Long> productIds) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public Coupon {
        productIds = Set.copyOf(productIds);
    }

    /** For the whole order. */
    public Coupon(String code, DiscountType type, BigDecimal value, BigDecimal maxDiscount, BigDecimal minSubtotal,
                  Instant validFrom, Instant validTo, boolean active) {
        this(code, type, value, maxDiscount, minSubtotal, validFrom, validTo, active, Set.of());
    }

    /** Result of checking one coupon against one order. discount is zero when not eligible. */
    public record Check(Coupon coupon, boolean eligible, BigDecimal discount, String reason) {
    }

    /** Only the lines this coupon covers count, both for its minimum and for the discount. */
    public Check check(List<Line> lines, Instant now) {
        List<Line> covered = productIds.isEmpty() ? lines
                : lines.stream().filter(line -> productIds.contains(line.demand().productId())).toList();
        if (covered.isEmpty()) {
            return new Check(this, false, BigDecimal.ZERO.setScale(2), code + " is only for certain products, none of them in this order");
        }
        return check(covered.stream().map(Line::subtotal).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add), now);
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
        if (!productIds.isEmpty()) {
            what += " on certain products";
        }
        return new Check(this, true, discount.setScale(2, RoundingMode.UNNECESSARY), code + ": " + what);
    }
}
