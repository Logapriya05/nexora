package com.nexora.showcase;

import static java.util.stream.Collectors.groupingBy;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.pricing.service.BuyingAdvice;
import com.nexora.pricing.service.BuyingAdvice.DayPrice;
import com.nexora.pricing.service.BuyingAdvice.Verdict;
import com.nexora.showcase.ShowcaseCatalog.Offer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Was the advice right afterwards? Tried on every product and day of a simulated year, which is no proof for real shops. */
class ShowcaseAdviceTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final int DAYS = 360;
    private static final int PAST = 60;
    private static final int AHEAD = 14;

    private static final class Tally {
        int given;
        int cheaperSoon;

        double percent() {
            return 100.0 * cheaperSoon / given;
        }
    }

    @Test
    void pricesFallMuchMoreOftenAfterWaitThanAfterBuyNow() {
        Map<Verdict, Tally> tallies = new EnumMap<>(Verdict.class);
        ShowcaseCatalog.load().offers().stream().collect(groupingBy(o -> o.product().normalizedTitle())).values()
                .forEach(offers -> judge(lowestPerDay(offers), tallies));

        // Measured with the groceries-only catalog (D58): 96.5 % after WAIT, 76.1 % after USUAL_PRICE, 43.9 % after BUY_NOW.
        assertThat(tallies.get(Verdict.WAIT).percent()).isGreaterThan(90);
        assertThat(tallies.get(Verdict.BUY_NOW).percent()).isLessThan(45);
    }

    private static void judge(List<Optional<BigDecimal>> lowest, Map<Verdict, Tally> tallies) {
        for (int day = PAST; day < DAYS - AHEAD; day++) {
            if (lowest.get(day).isEmpty()) {
                continue;
            }
            BigDecimal price = lowest.get(day).get();
            List<DayPrice> past = new ArrayList<>();
            for (int i = day - PAST; i < day; i++) {
                LocalDate date = START.plusDays(i);
                lowest.get(i).ifPresent(p -> past.add(new DayPrice(date, p)));
            }
            BigDecimal clearlyCheaper = price.multiply(new BigDecimal("0.97"));
            Tally tally = tallies.computeIfAbsent(BuyingAdvice.of(price, past).verdict(), v -> new Tally());
            tally.given++;
            if (lowest.subList(day + 1, day + 1 + AHEAD).stream().flatMap(Optional::stream)
                    .anyMatch(p -> p.compareTo(clearlyCheaper) <= 0)) {
                tally.cheaperSoon++;
            }
        }
    }

    private static List<Optional<BigDecimal>> lowestPerDay(List<Offer> offers) {
        return IntStream.range(0, DAYS).mapToObj(START::plusDays).map(day -> offers.stream()
                .filter(o -> ShowcaseMarket.inStock(o, day)).map(o -> ShowcaseMarket.price(o, day))
                .min(BigDecimal::compareTo)).toList();
    }
}
