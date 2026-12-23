package com.nexora.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Is today's price a good one, compared with the days before? Describes the past and predicts nothing.
 *
 * @param price            the lowest price now; null for NO_CURRENT_PRICE
 * @param usualPrice       the median of the daily lowest prices; like the fields below it is null without enough history
 * @param percentFromUsual negative when today is cheaper than usual
 * @param lowestOn         the latest day with the lowest price
 * @param daysCompared     days before today on which a price was seen
 * @param cheaperDays      how many of them were cheaper than today
 */
public record BuyingAdvice(Verdict verdict, BigDecimal price, BigDecimal usualPrice, BigDecimal percentFromUsual,
                           BigDecimal lowest, LocalDate lowestOn, BigDecimal highest, int daysCompared, int cheaperDays) {

    public enum Verdict {
        /** Clearly below the usual price. */
        BUY_NOW,
        /** Clearly above the usual price. */
        WAIT,
        /** Close to the usual price. Neither a bargain nor dear; says nothing about whether waiting would pay. */
        USUAL_PRICE,
        NOT_ENOUGH_HISTORY,
        /** No store has it in stock with a price that is recent enough. */
        NO_CURRENT_PRICE
    }

    public record DayPrice(LocalDate day, BigDecimal price) {
    }

    /** With fewer days one ordinary offer would already look like the usual price. */
    public static final int MIN_DAYS = 14;
    /** Differences below this are everyday movement. */
    static final BigDecimal CLEAR_PERCENT = new BigDecimal("3");

    static BuyingAdvice withoutPrice() {
        return new BuyingAdvice(Verdict.NO_CURRENT_PRICE, null, null, null, null, null, null, 0, 0);
    }

    /** @param before the lowest price of each day before today, in any order */
    public static BuyingAdvice of(BigDecimal today, List<DayPrice> before) {
        int cheaper = (int) before.stream().filter(d -> d.price().compareTo(today) < 0).count();
        if (before.size() < MIN_DAYS) {
            return new BuyingAdvice(Verdict.NOT_ENOUGH_HISTORY, today, null, null, null, null, null, before.size(), cheaper);
        }
        List<DayPrice> byPrice = before.stream()
                .sorted(Comparator.comparing(DayPrice::price).thenComparing(DayPrice::day, Comparator.reverseOrder())).toList();
        BigDecimal usual = median(byPrice);
        BigDecimal percent = PriceChange.between(usual, today).percent();
        return new BuyingAdvice(verdict(percent), today, usual, percent, byPrice.get(0).price(), byPrice.get(0).day(),
                byPrice.get(byPrice.size() - 1).price(), before.size(), cheaper);
    }

    private static Verdict verdict(BigDecimal percentFromUsual) {
        if (percentFromUsual == null || percentFromUsual.abs().compareTo(CLEAR_PERCENT) < 0) { // null: usually free
            return Verdict.USUAL_PRICE;
        }
        return percentFromUsual.signum() < 0 ? Verdict.BUY_NOW : Verdict.WAIT;
    }

    /** Not the average, which a few days of a deep offer would pull down. */
    private static BigDecimal median(List<DayPrice> byPrice) {
        int middle = byPrice.size() / 2;
        BigDecimal upper = byPrice.get(middle).price();
        return byPrice.size() % 2 == 1 ? upper
                : upper.add(byPrice.get(middle - 1).price()).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
    }
}
