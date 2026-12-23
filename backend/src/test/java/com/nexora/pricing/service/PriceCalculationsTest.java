package com.nexora.pricing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.pricing.service.PriceHistorySummary.Point;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceCalculationsTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void priceChangeUsesExactDecimalArithmetic() {
        PriceChange c = PriceChange.between(d("0.30"), d("0.10"));
        assertThat(c.amount()).isEqualTo(d("-0.20")); // double arithmetic would give -0.19999999999999998
        assertThat(c.percent()).isEqualTo(d("-66.67"));
        assertThat(c.direction()).isEqualTo(PriceChange.Direction.DOWN);
    }

    @Test
    void unchangedPriceIsNoChange() {
        PriceChange c = PriceChange.between(d("145.00"), d("145.00"));
        assertThat(c.amount()).isEqualByComparingTo("0");
        assertThat(c.percent()).isEqualByComparingTo("0");
        assertThat(c.direction()).isEqualTo(PriceChange.Direction.UNCHANGED);
    }

    @Test
    void percentRoundsHalfUpOnce() {
        assertThat(PriceChange.between(d("145.00"), d("134.00")).percent()).isEqualTo(d("-7.59"));
        assertThat(PriceChange.between(d("200.00"), d("201.01")).percent()).isEqualTo(d("0.51"));
    }

    @Test
    void percentIsNullFromZero() {
        PriceChange c = PriceChange.between(d("0.00"), d("5.00"));
        assertThat(c.percent()).isNull();
        assertThat(c.direction()).isEqualTo(PriceChange.Direction.UP);
    }

    @Test
    void summaryCountsDropsAndExtremes() {
        Instant t = Instant.parse("2026-12-01T00:00:00Z");
        PriceHistorySummary s = PriceHistorySummary.of(List.of(
                new Point(t, d("145.00")), new Point(t.plusSeconds(60), d("150.00")),
                new Point(t.plusSeconds(120), d("141.50")), new Point(t.plusSeconds(180), d("134.00"))));
        assertThat(s.observationCount()).isEqualTo(4);
        assertThat(s.lowest()).isEqualTo(d("134.00"));
        assertThat(s.highest()).isEqualTo(d("150.00"));
        assertThat(s.priceDrops()).isEqualTo(2);
        assertThat(s.change().amount()).isEqualTo(d("-11.00"));
    }

    @Test
    void emptySummaryHasNoChange() {
        assertThat(PriceHistorySummary.of(List.of()).change()).isNull();
    }

    @Test
    void freshnessWindows() {
        Instant now = Instant.parse("2026-12-21T12:00:00Z");
        FreshnessPolicy policy = new FreshnessPolicy(new PricingProperties(Duration.ofHours(24), Duration.ofDays(7)),
                Clock.fixed(now, ZoneOffset.UTC));
        assertThat(policy.classify(now.minus(Duration.ofHours(24)))).isEqualTo(Freshness.FRESH);
        assertThat(policy.classify(now.minus(Duration.ofHours(24)).minusMillis(1))).isEqualTo(Freshness.AGING);
        assertThat(policy.classify(now.minus(Duration.ofDays(7)))).isEqualTo(Freshness.AGING);
        assertThat(policy.classify(now.minus(Duration.ofDays(7)).minusMillis(1))).isEqualTo(Freshness.STALE);
    }
}
