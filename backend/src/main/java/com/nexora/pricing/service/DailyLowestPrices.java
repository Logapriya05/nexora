package com.nexora.pricing.service;

import com.nexora.pricing.service.BuyingAdvice.DayPrice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What a shopper would have paid at the cheapest of several stores, day by day. */
final class DailyLowestPrices {

    /** The last price a store showed on a day. */
    record StorePrice(long listingId, LocalDate day, BigDecimal price) {
    }

    private DailyLowestPrices() {
    }

    /**
     * A store that was not seen on a day still counts with its last price, for at most {@code carryDays}. Otherwise the
     * lowest price would jump whenever only the dearer store was seen. Days on which no store was seen are left out, so
     * two old prices cannot pass for weeks of history.
     *
     * @param from first day of the result; earlier prices are only carried into it
     */
    static List<DayPrice> of(List<StorePrice> prices, LocalDate from, int carryDays) {
        Map<LocalDate, List<StorePrice>> byDay = new TreeMap<>();
        prices.forEach(p -> byDay.computeIfAbsent(p.day(), day -> new ArrayList<>()).add(p));
        Map<Long, StorePrice> latest = new HashMap<>();
        List<DayPrice> result = new ArrayList<>();
        byDay.forEach((day, seen) -> {
            seen.forEach(p -> latest.put(p.listingId(), p));
            if (!day.isBefore(from)) {
                LocalDate oldest = day.minusDays(carryDays);
                BigDecimal lowest = latest.values().stream().filter(p -> !p.day().isBefore(oldest))
                        .map(StorePrice::price).min(BigDecimal::compareTo).orElseThrow();
                result.add(new DayPrice(day, lowest));
            }
        });
        return result;
    }
}
