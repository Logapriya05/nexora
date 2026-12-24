package com.nexora.showcase;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.showcase.ShowcaseCatalog.Offer;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ShowcaseMarketTest {

    private static final LocalDate START = LocalDate.of(2026, 10, 1);
    private static final ShowcaseCatalog CATALOG = ShowcaseCatalog.load();

    @Test
    void everyProductIsDistinctHasAPictureAndSeveralStores() {
        assertThat(CATALOG.products()).hasSizeBetween(100, 200)
                .extracting(ShowcaseCatalog.Product::normalizedTitle).doesNotHaveDuplicates();
        assertThat(CATALOG.products()).allSatisfy(p -> {
            assertThat(ShowcaseCatalog.CATEGORIES).extracting(ShowcaseCatalog.Category::slug).contains(p.category());
            assertThat(Files.exists(Path.of("../frontend/src/assets/products", p.image() + ".webp"))).as(p.image()).isTrue();
        });
        assertThat(CATALOG.offers().stream().collect(Collectors.groupingBy(Offer::product)).values())
                .hasSize(CATALOG.products().size()).allMatch(offers -> offers.size() >= 2);
    }

    @Test
    void pricesStayCloseToTheUsualPriceAndChange() {
        for (Offer offer : CATALOG.offers()) {
            List<BigDecimal> prices = START.datesUntil(START.plusDays(365)).map(day -> ShowcaseMarket.price(offer, day)).toList();
            double usual = offer.product().usualPrice().doubleValue();
            assertThat(prices).as(offer.externalId())
                    .allMatch(price -> price.doubleValue() > usual * 0.55 && price.doubleValue() < usual * 1.4);
            assertThat(prices.stream().distinct().count()).as(offer.externalId()).isGreaterThan(1);
        }
    }

    @Test
    void theSameDayAlwaysHasTheSamePrices() {
        ShowcaseCatalog again = ShowcaseCatalog.load();
        assertThat(again.offers()).isEqualTo(CATALOG.offers());
        assertThat(again.offers()).allMatch(offer -> ShowcaseMarket.price(offer, START)
                .equals(ShowcaseMarket.price(CATALOG.offersByExternalId().get(offer.externalId()), START)));
    }

    @Test
    void aNewDayStartsAtSixInTheMorningInIndia() {
        assertThat(todayAt("2026-12-22T00:29:59Z")).isEqualTo("2026-12-21");
        assertThat(todayAt("2026-12-22T00:30:00Z")).isEqualTo("2026-12-22");
        assertThat(calendarAt("2026-12-22T00:30:00Z").observedAt(LocalDate.of(2026, 12, 22)))
                .isEqualTo("2026-12-22T00:30:00Z");
    }

    private static LocalDate todayAt(String instant) {
        return calendarAt(instant).today();
    }

    private static ShowcaseCalendar calendarAt(String instant) {
        return new ShowcaseCalendar(new ShowcaseProperties(true, 60, LocalTime.of(6, 0), ZoneId.of("Asia/Kolkata"),
                Duration.ofHours(24)), Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }
}
