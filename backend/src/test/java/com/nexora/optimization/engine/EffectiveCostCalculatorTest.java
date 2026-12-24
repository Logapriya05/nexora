package com.nexora.optimization.engine;

import static com.nexora.optimization.engine.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EffectiveCostCalculatorTest {

    private final EffectiveCostCalculator calculator = new EffectiveCostCalculator();

    @Test
    void addsItemShippingPerUnitDeliveryAndOrderFee() {
        StoreTerms t = terms(1, "49.00", "499.00", "15.00", null);
        OrderCost cost = calculator.price(t, List.of(new Line(demand(1, 2), offer(10, 1, 1, "100.10", "5.05"))), NOW);

        assertThat(cost.itemSubtotal()).isEqualByComparingTo("200.20");
        assertThat(cost.itemShipping()).isEqualByComparingTo("10.10");
        assertThat(cost.deliveryFee()).isEqualByComparingTo("49.00");
        assertThat(cost.orderFee()).isEqualByComparingTo("15.00");
        assertThat(cost.total()).isEqualByComparingTo("274.30");
        assertThat(cost.total().scale()).isEqualTo(2);
    }

    @Test
    void freeDeliveryAtExactlyTheThreshold() {
        StoreTerms t = terms(1, "99.00", "999.00", "0.00", null);
        OrderCost cost = calculator.price(t, List.of(new Line(demand(1, 1), offer(10, 1, 1, "999.00", "0.00"))), NOW);
        assertThat(cost.deliveryFee()).isEqualByComparingTo("0.00");
        assertThat(cost.total()).isEqualByComparingTo("999.00");
    }

    @Test
    void minimumOrderIsCheckedOnItemSubtotal() {
        StoreTerms t = terms(1, "0.00", null, "0.00", "500.00");
        OrderCost below = calculator.price(t, List.of(new Line(demand(1, 1), offer(10, 1, 1, "499.99", "50.00"))), NOW);
        OrderCost at = calculator.price(t, List.of(new Line(demand(1, 1), offer(10, 1, 1, "500.00", "0.00"))), NOW);
        assertThat(below.meetsMinimum()).isFalse();
        assertThat(at.meetsMinimum()).isTrue();
    }

    @Test
    void couponOnlyWhenEligibleAndBestOneWins() {
        StoreTerms t = terms(1, "0.00", null, "0.00", null,
                flat("FLAT100", "100.00", "1000.00"), percent("PCT10", "10", "150.00", "1000.00"));
        OrderCost small = calculator.price(t, List.of(new Line(demand(1, 1), offer(10, 1, 1, "999.99", "0"))), NOW);
        assertThat(small.discount()).isEqualByComparingTo("0.00");
        assertThat(small.couponCode()).isNull();
        assertThat(small.notes()).anyMatch(n -> n.contains("short by \u20b90.01"));

        OrderCost mid = calculator.price(t, List.of(new Line(demand(1, 1), offer(10, 1, 1, "1200.00", "0"))), NOW);
        assertThat(mid.couponCode()).isEqualTo("PCT10");   // 120.00 > 100.00
        assertThat(mid.discount()).isEqualByComparingTo("120.00");

        OrderCost big = calculator.price(t, List.of(new Line(demand(1, 1), offer(10, 1, 1, "5000.00", "0"))), NOW);
        assertThat(big.discount()).isEqualByComparingTo("150.00"); // capped
        assertThat(big.total()).isEqualByComparingTo("4850.00");
    }

    @Test
    void couponForCertainProductsCountsOnlyThem() {
        Coupon any = percent("RICE10", "10", null, "300.00");
        Coupon rice = new Coupon(any.code(), any.type(), any.value(), null, any.minSubtotal(), any.validFrom(), any.validTo(),
                true, java.util.Set.of(1L));
        StoreTerms t = terms(1, "0.00", null, "0.00", null, rice);
        Line rice400 = new Line(demand(1, 1), offer(10, 1, 1, "400.00", "0"));
        Line rice200 = new Line(demand(1, 1), offer(11, 1, 1, "200.00", "0"));
        Line phone = new Line(demand(2, 1), offer(12, 1, 2, "9000.00", "0"));

        assertThat(calculator.price(t, List.of(rice400, phone), NOW).discount()).isEqualByComparingTo("40.00");
        // The phone does not help to reach the coupon's minimum.
        assertThat(calculator.price(t, List.of(rice200, phone), NOW).discount()).isEqualByComparingTo("0.00");
        OrderCost without = calculator.price(t, List.of(phone), NOW);
        assertThat(without.discount()).isEqualByComparingTo("0.00");
        assertThat(without.notes()).anyMatch(n -> n.contains("only for certain products"));
    }

    @Test
    void percentageRoundsHalfUpOnce() {
        Coupon c = percent("P", "5", null, "0");
        assertThat(c.check(inr("10.10"), NOW).discount()).isEqualByComparingTo("0.51"); // 0.505 -> 0.51
        assertThat(c.check(inr("10.09"), NOW).discount()).isEqualByComparingTo("0.50"); // 0.5045 -> 0.50
    }

    @Test
    void expiredInactiveAndFutureCouponsAreNotApplied() {
        Coupon expired = new Coupon("OLD", DiscountType.FLAT, inr("50"), null, inr("0"),
                Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"), true);
        Coupon future = new Coupon("NEW", DiscountType.FLAT, inr("50"), null, inr("0"),
                Instant.parse("2027-01-01T00:00:00Z"), Instant.parse("2027-02-01T00:00:00Z"), true);
        Coupon inactive = new Coupon("OFF", DiscountType.FLAT, inr("50"), null, inr("0"),
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-02-01T00:00:00Z"), false);
        assertThat(expired.check(inr("100"), NOW).eligible()).isFalse();
        assertThat(future.check(inr("100"), NOW).eligible()).isFalse();
        assertThat(inactive.check(inr("100"), NOW).eligible()).isFalse();
    }

    @Test
    void flatDiscountNeverExceedsSubtotal() {
        Coupon c = flat("BIG", "500.00", "0");
        assertThat(c.check(inr("120.00"), NOW).discount()).isEqualByComparingTo("120.00");
    }

    @Test
    void storeWithoutRulesIsPricedWithoutOrderChargesAndSaysSo() {
        OrderCost cost = calculator.price(StoreTerms.noRules(9, "New Store"),
                List.of(new Line(demand(1, 3), offer(10, 9, 1, "10.00", "1.00"))), NOW);
        assertThat(cost.total()).isEqualByComparingTo("33.00");
        assertThat(cost.notes()).anyMatch(n -> n.contains("No delivery, fee or minimum-order rules"));
    }

    @Test
    void rejectsLinesFromAnotherStore() {
        assertThatThrownBy(() -> calculator.price(terms(1, "0", null, "0", null),
                List.of(new Line(demand(1, 1), offer(10, 2, 1, "1", "0"))), NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
