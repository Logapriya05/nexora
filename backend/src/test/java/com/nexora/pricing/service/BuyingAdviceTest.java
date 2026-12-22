package com.nexora.pricing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.pricing.service.BuyingAdvice.DayPrice;
import com.nexora.pricing.service.BuyingAdvice.Verdict;
import com.nexora.pricing.service.DailyLowestPrices.StorePrice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BuyingAdviceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static List<DayPrice> days(String... prices) {
        return IntStream.range(0, prices.length).mapToObj(i -> new DayPrice(DAY.plusDays(i), d(prices[i]))).toList();
    }

    private static List<DayPrice> always(int days, String price) {
        return IntStream.range(0, days).mapToObj(i -> new DayPrice(DAY.plusDays(i), d(price))).toList();
    }

    @ParameterizedTest
    @CsvSource({"50.00, BUY_NOW", "97.00, BUY_NOW", "97.01, USUAL_PRICE", "100.00, USUAL_PRICE", "102.99, USUAL_PRICE",
            "103.00, WAIT", "150.00, WAIT"})
    void threePercentFromTheUsualPriceIsClear(String today, Verdict expected) {
        BuyingAdvice advice = BuyingAdvice.of(d(today), always(20, "100.00"));
        assertThat(advice.usualPrice()).isEqualByComparingTo("100");
        assertThat(advice.verdict()).isEqualTo(expected);
    }

    @Test
    void explainsItselfWithThePast() {
        BuyingAdvice advice = BuyingAdvice.of(d("110.00"), days("100.00", "90.00", "100.00", "120.00", "100.00", "90.00",
                "100.00", "100.00", "110.00", "101.00", "102.00", "103.00", "100.00", "104.00"));
        assertThat(advice.verdict()).isEqualTo(Verdict.WAIT);
        assertThat(advice.usualPrice()).isEqualTo(d("100.00"));
        assertThat(advice.percentFromUsual()).isEqualTo(d("10.00"));
        assertThat(advice.lowest()).isEqualTo(d("90.00"));
        assertThat(advice.lowestOn()).as("the latest of the cheapest days").isEqualTo(DAY.plusDays(5));
        assertThat(advice.highest()).isEqualTo(d("120.00"));
        assertThat(advice.daysCompared()).isEqualTo(14);
        assertThat(advice.cheaperDays()).as("the same price is not cheaper").isEqualTo(12);
    }

    @Test
    void aShortDeepOfferDoesNotChangeTheUsualPrice() {
        List<DayPrice> past = IntStream.range(0, 20)
                .mapToObj(i -> new DayPrice(DAY.plusDays(i), d(i < 5 ? "40.00" : "100.00"))).toList();
        // The average is 85, which would call an ordinary price of 100 dear.
        assertThat(BuyingAdvice.of(d("100.00"), past).verdict()).isEqualTo(Verdict.USUAL_PRICE);
    }

    @Test
    void anEvenNumberOfDaysTakesTheMiddleOfTwo() {
        List<DayPrice> past = IntStream.range(0, 14)
                .mapToObj(i -> new DayPrice(DAY.plusDays(i), d(i < 7 ? "10.00" : "10.05"))).toList();
        assertThat(BuyingAdvice.of(d("10.00"), past).usualPrice()).isEqualTo(d("10.03"));
    }

    @Test
    void thirteenDaysAreNotEnough() {
        BuyingAdvice advice = BuyingAdvice.of(d("50.00"), always(13, "100.00"));
        assertThat(advice.verdict()).isEqualTo(Verdict.NOT_ENOUGH_HISTORY);
        assertThat(advice.usualPrice()).isNull();
        assertThat(advice.daysCompared()).isEqualTo(13);
        assertThat(BuyingAdvice.of(d("50.00"), always(14, "100.00")).verdict()).isEqualTo(Verdict.BUY_NOW);
    }

    @Test
    void aUsualPriceOfZeroGivesNoPercent() {
        assertThat(BuyingAdvice.of(d("5.00"), always(14, "0.00")).verdict()).isEqualTo(Verdict.USUAL_PRICE);
    }

    @Test
    void aStoreThatWasNotSeenKeepsItsPriceForSomeDays() {
        List<DayPrice> lowest = DailyLowestPrices.of(List.of(
                new StorePrice(1, DAY, d("80.00")),
                new StorePrice(2, DAY.plusDays(3), d("100.00")),
                new StorePrice(2, DAY.plusDays(7), d("100.00")),
                new StorePrice(2, DAY.plusDays(8), d("100.00"))), DAY, 7);
        assertThat(lowest).containsExactly(
                new DayPrice(DAY, d("80.00")),
                new DayPrice(DAY.plusDays(3), d("80.00")),
                new DayPrice(DAY.plusDays(7), d("80.00")),
                new DayPrice(DAY.plusDays(8), d("100.00")));
    }

    @Test
    void daysBeforeTheWindowAreOnlyCarriedIntoIt() {
        assertThat(DailyLowestPrices.of(List.of(new StorePrice(1, DAY.minusDays(2), d("80.00")),
                new StorePrice(2, DAY, d("100.00"))), DAY, 7)).containsExactly(new DayPrice(DAY, d("80.00")));
    }
}
