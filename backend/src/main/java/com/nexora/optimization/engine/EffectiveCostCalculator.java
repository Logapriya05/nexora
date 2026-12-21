package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * effective cost = item subtotal + mandatory item shipping + mandatory delivery and order fees
 * - the best eligible coupon. Pure and deterministic: all inputs, including "now", are arguments.
 */
public final class EffectiveCostCalculator {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    public OrderCost price(StoreTerms terms, List<Line> lines, Instant now) {
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("An order needs at least one line");
        }
        List<String> notes = new ArrayList<>();
        BigDecimal subtotal = ZERO;
        BigDecimal shipping = ZERO;
        for (Line line : lines) {
            if (line.offer().storeId() != terms.storeId()) {
                throw new IllegalArgumentException("Line from store " + line.offer().storeId()
                        + " priced with terms of store " + terms.storeId());
            }
            subtotal = subtotal.add(line.subtotal());
            shipping = shipping.add(line.shipping());
        }
        if (!terms.rulesOnRecord()) {
            notes.add("No delivery, fee or minimum-order rules on record for " + terms.storeName()
                    + "; only item prices and item shipping are counted");
        }

        BigDecimal delivery = terms.deliveryFee();
        if (terms.freeDeliveryThreshold() != null && subtotal.compareTo(terms.freeDeliveryThreshold()) >= 0) {
            delivery = ZERO;
            if (terms.deliveryFee().signum() > 0) {
                notes.add("Free delivery: item subtotal reaches " + Money.format(terms.freeDeliveryThreshold()));
            }
        } else if (delivery.signum() > 0) {
            notes.add("Delivery fee " + Money.format(delivery) + (terms.freeDeliveryThreshold() == null ? ""
                    : " (free from " + Money.format(terms.freeDeliveryThreshold()) + ", short by "
                            + Money.format(terms.freeDeliveryThreshold().subtract(subtotal)) + ")"));
        }
        if (terms.orderFee().signum() > 0) {
            notes.add("Mandatory order fee " + Money.format(terms.orderFee()));
        }

        boolean meetsMinimum = terms.minOrderValue() == null || subtotal.compareTo(terms.minOrderValue()) >= 0;
        if (!meetsMinimum) {
            notes.add("Below the minimum order of " + Money.format(terms.minOrderValue()) + " (item subtotal "
                    + Money.format(subtotal) + ")");
        }

        Coupon.Check best = null;
        for (Coupon coupon : terms.coupons()) {
            Coupon.Check check = coupon.check(subtotal, now);
            if (!check.eligible()) {
                notes.add("Coupon not applied: " + check.reason());
            } else if (best == null || check.discount().compareTo(best.discount()) > 0
                    || (check.discount().compareTo(best.discount()) == 0
                        && check.coupon().code().compareTo(best.coupon().code()) < 0)) {
                best = check;
            }
        }
        BigDecimal discount = best == null ? ZERO : best.discount();
        if (best != null) {
            notes.add("Coupon applied: " + best.reason() + " = -" + Money.format(discount));
        }

        BigDecimal total = subtotal.add(shipping).add(delivery).add(terms.orderFee()).subtract(discount);
        List<Line> sorted = lines.stream()
                .sorted(Comparator.comparingLong((Line l) -> l.demand().productId()))
                .toList();
        return new OrderCost(terms.storeId(), terms.storeName(), sorted, subtotal, shipping, delivery,
                terms.orderFee(), discount, best == null ? null : best.coupon().code(), total, meetsMinimum, notes);
    }
}
