package com.nexora.pricing.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Statistics over the observations in a time window, computed in memory from a bounded list.
 *
 * @param priceDrops number of times an observation was cheaper than the one before it
 */
public record PriceHistorySummary(int observationCount, BigDecimal lowest, BigDecimal highest,
                                  BigDecimal first, BigDecimal latest, PriceChange change, int priceDrops) {

    public record Point(Instant observedAt, BigDecimal price) {
    }

    /** @param points ordered by observedAt ascending */
    public static PriceHistorySummary of(List<Point> points) {
        if (points.isEmpty()) {
            return new PriceHistorySummary(0, null, null, null, null, null, 0);
        }
        BigDecimal lowest = points.get(0).price();
        BigDecimal highest = lowest;
        int drops = 0;
        for (int i = 1; i < points.size(); i++) {
            BigDecimal price = points.get(i).price();
            if (price.compareTo(lowest) < 0) {
                lowest = price;
            }
            if (price.compareTo(highest) > 0) {
                highest = price;
            }
            if (price.compareTo(points.get(i - 1).price()) < 0) {
                drops++;
            }
        }
        BigDecimal first = points.get(0).price();
        BigDecimal latest = points.get(points.size() - 1).price();
        return new PriceHistorySummary(points.size(), lowest, highest, first, latest,
                PriceChange.between(first, latest), drops);
    }
}
