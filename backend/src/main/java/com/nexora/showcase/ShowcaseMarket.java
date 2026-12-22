package com.nexora.showcase;

import com.nexora.showcase.ShowcaseCatalog.Offer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Set;

/**
 * Simulated prices as a pure function of offer and day. The same day always has the same price, so days that were missed
 * while the application slept can be filled in later, and running twice changes nothing.
 */
final class ShowcaseMarket {

    private static final Set<String> FRESH = Set.of("fruits", "vegetables");
    private static final int DEAL_CYCLE_DAYS = 15;

    private ShowcaseMarket() {
    }

    static BigDecimal price(Offer offer, LocalDate day) {
        String product = offer.product().normalizedTitle();
        String id = offer.externalId();
        long t = day.toEpochDay();
        boolean fresh = FRESH.contains(offer.product().category());
        boolean electronics = "E".equals(offer.product().group());

        double factor = 0.96 + 0.10 * random("level", id);
        if (fresh) { // harvest and weather: all stores move together
            factor *= 1 + 0.10 * wave(t, 23, random("phase1", product)) + 0.06 * wave(t, 61, random("phase2", product));
        }
        // Stores keep a price for some days, then change it a little.
        int holds = fresh ? 1 : electronics ? 7 : 5;
        double spread = fresh ? 0.05 : electronics ? 0.05 : 0.07;
        long step = Math.floorDiv(t + (long) (holds * random("offset", id)), holds);
        factor *= 1 + spread * (random("step", id, Long.toString(step)) - 0.5);
        factor *= 1 - deal(id, t, electronics ? 0.06 : 0.09, electronics ? 0.16 : 0.24);

        return round(offer.product().usualPrice().doubleValue() * factor);
    }

    static boolean inStock(Offer offer, LocalDate day) {
        return offer.product().everywhere()
                || random("stock", offer.externalId(), Long.toString(Math.floorDiv(day.toEpochDay(), 4))) >= 0.05;
    }

    /** In some cycles the store has an offer for three to five days. */
    private static double deal(String id, long t, double smallest, double largest) {
        long shifted = t + (long) (DEAL_CYCLE_DAYS * random("dealOffset", id));
        String cycle = Long.toString(Math.floorDiv(shifted, DEAL_CYCLE_DAYS));
        int dayOfCycle = Math.floorMod(shifted, DEAL_CYCLE_DAYS);
        int start = (int) (10 * random("dealStart", id, cycle));
        int length = 3 + (int) (3 * random("dealLength", id, cycle));
        boolean on = random("deal", id, cycle) < 0.35 && dayOfCycle >= start && dayOfCycle < start + length;
        return on ? smallest + (largest - smallest) * random("dealDepth", id, cycle) : 0;
    }

    private static double wave(long t, int period, double phase) {
        return Math.sin(2 * Math.PI * ((double) t / period + phase));
    }

    /** Whole rupees; from 1000 on the usual "ends in 9". */
    private static BigDecimal round(double value) {
        long rupees = Math.max(1, Math.round(value));
        return BigDecimal.valueOf(rupees >= 1000 ? Math.round(rupees / 10.0) * 10 - 1 : rupees).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Evenly spread in [0, 1) and fixed for the same words: FNV-1a, then the SplitMix64 finish. */
    static double random(String... words) {
        long h = 0xcbf29ce484222325L;
        for (String word : words) {
            for (int i = 0; i < word.length(); i++) {
                h = (h ^ word.charAt(i)) * 0x100000001b3L;
            }
            h = (h ^ 0xff) * 0x100000001b3L;
        }
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
