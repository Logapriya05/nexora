package com.nexora.optimization.engine;

import static com.nexora.optimization.engine.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class ShoppingOptimizerTest {

    private static final OptimizationConstraints DEFAULTS = new OptimizationConstraints(3, false, 50_000);

    private final ShoppingOptimizer optimizer = new ShoppingOptimizer();

    @Test
    void greedyBaselineMissesFreeDeliveryThatSingleStoreGets() {
        Map<Long, StoreTerms> terms = Map.of(
                1L, terms(1, "100.00", "500.00", "0.00", null),
                2L, terms(2, "0.00", null, "0.00", null));
        List<Offer> offers = List.of(
                offer(1, 1, 1, "300.00", "0"), offer(2, 2, 1, "290.00", "0"),
                offer(3, 1, 2, "250.00", "0"), offer(4, 2, 2, "270.00", "0"));

        OptimizationOutcome out = optimizer.optimize(List.of(demand(1, 1), demand(2, 1)), offers, terms, DEFAULTS, NOW);

        assertThat(out.baseline().total()).isEqualByComparingTo("640.00"); // 290 + 250 + 100 delivery
        assertThat(out.singleStore().total()).isEqualByComparingTo("550.00");
        assertThat(out.multiStore().total()).isEqualByComparingTo("550.00");
        assertThat(out.recommended()).isEqualTo(PlanType.SINGLE_STORE);
        assertThat(out.summary()).anyMatch(s -> s.contains("\u20b990 more"));
        assertThat(out.storeCandidates()).extracting(StoreCandidate::total)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("550.00"), new BigDecimal("560.00"));
    }

    @Test
    void multiStoreWinsWhenSplittingIsCheaperAndRespectsStoreLimit() {
        Map<Long, StoreTerms> terms = Map.of();
        List<Offer> offers = List.of(
                offer(1, 1, 1, "100.00", "0"), offer(2, 2, 1, "500.00", "0"),
                offer(3, 1, 2, "500.00", "0"), offer(4, 2, 2, "100.00", "0"));
        List<Demand> demands = List.of(demand(1, 1), demand(2, 1));

        OptimizationOutcome split = optimizer.optimize(demands, offers, terms, DEFAULTS, NOW);
        // Greedy is already optimal here; on a tie the simpler baseline is recommended.
        assertThat(split.recommended()).isEqualTo(PlanType.BASELINE);
        assertThat(split.multiStore().total()).isEqualByComparingTo("200.00");
        assertThat(split.multiStore().storeCount()).isEqualTo(2);
        assertThat(split.summary()).anyMatch(s -> s.contains("saves \u20b9400 compared"));

        OptimizationOutcome oneStore = optimizer.optimize(demands, offers, terms,
                new OptimizationConstraints(1, false, 50_000), NOW);
        assertThat(oneStore.multiStore().total()).isEqualByComparingTo("600.00");
        assertThat(oneStore.baseline().status()).isEqualTo(PlanStatus.INFEASIBLE); // needs 2 stores
        assertThat(oneStore.recommended()).isEqualTo(PlanType.SINGLE_STORE);
    }

    @Test
    void minimumOrderMakesASplitInfeasible() {
        Map<Long, StoreTerms> terms = Map.of(2L, terms(2, "0.00", null, "0.00", "300.00"));
        List<Offer> offers = List.of(
                offer(1, 1, 1, "100.00", "0"), offer(2, 2, 1, "500.00", "0"),
                offer(3, 1, 2, "150.00", "0"), offer(4, 2, 2, "100.00", "0"));
        OptimizationOutcome out = optimizer.optimize(List.of(demand(1, 1), demand(2, 1)), offers, terms, DEFAULTS, NOW);
        // Store 2 alone gets 100 of subtotal from product 2: below its minimum of 300.
        assertThat(out.baseline().status()).isEqualTo(PlanStatus.INFEASIBLE);
        assertThat(out.multiStore().total()).isEqualByComparingTo("250.00"); // both from store 1
        assertThat(out.recommended()).isEqualTo(PlanType.SINGLE_STORE);
    }

    @Test
    void unavailableItemMakesTheRunInfeasibleWithAReason() {
        OptimizationOutcome out = optimizer.optimize(List.of(demand(1, 1), demand(2, 1)),
                List.of(offer(1, 1, 1, "10.00", "0")), Map.of(), DEFAULTS, NOW);
        assertThat(out.feasible()).isFalse();
        assertThat(out.unavailableItems()).containsExactly("Product 2");
        assertThat(out.summary().get(0)).contains("No valid offer for: Product 2");
    }

    @Test
    void staleOffersCanBeExcluded() {
        Offer stale = new Offer(1, 1, "Store 1", 1, "old", inr("10.00"), inr("0"), Freshness.STALE, NOW, false);
        Offer fresh = offer(2, 2, 1, "12.00", "0");
        OptimizationOutcome withStale = optimizer.optimize(List.of(demand(1, 1)), List.of(stale, fresh), Map.of(),
                DEFAULTS, NOW);
        assertThat(withStale.recommendedPlan().total()).isEqualByComparingTo("10.00");
        assertThat(withStale.warnings()).anyMatch(w -> w.contains("STALE"));

        OptimizationOutcome without = optimizer.optimize(List.of(demand(1, 1)), List.of(stale, fresh), Map.of(),
                new OptimizationConstraints(3, true, 50_000), NOW);
        assertThat(without.recommendedPlan().total()).isEqualByComparingTo("12.00");
        assertThat(without.staleOffersExcluded()).isEqualTo(1);
    }

    /** No store has everything and the lowest prices need six stores, so only the search can find a plan. */
    @RepeatedTest(20)
    void findsTheCheapestPlanForTheLongestList(org.junit.jupiter.api.RepetitionInfo info) {
        Random random = new Random(info.getCurrentRepetition());
        int stores = 6;
        int products = 25;
        long[][] paise = new long[products + 1][stores + 1];
        List<Offer> offers = new ArrayList<>();
        List<Demand> demands = new ArrayList<>();
        for (int p = 1; p <= products; p++) {
            demands.add(demand(p, 1));
            for (int s = 1; s <= stores; s++) {
                boolean missing = p % stores == s - 1;
                paise[p][s] = missing ? Long.MAX_VALUE : 2_000 + random.nextInt(20_000);
                if (!missing) {
                    offers.add(offer(p * 10L + s, s, p, BigDecimal.valueOf(paise[p][s], 2).toPlainString(), "0"));
                }
            }
        }
        // Without charges the best plan for a pair of stores is the lower price for each item.
        long expected = Long.MAX_VALUE;
        for (int a = 1; a <= stores; a++) {
            for (int b = a + 1; b <= stores; b++) {
                long total = 0;
                for (int p = 1; p <= products; p++) {
                    total += Math.min(paise[p][a], paise[p][b]);
                }
                expected = Math.min(expected, total);
            }
        }

        OptimizationOutcome out = optimizer.optimize(demands, offers, Map.of(), new OptimizationConstraints(2, false, 50_000), NOW);

        assertThat(out.baseline().feasible()).isFalse();
        assertThat(out.singleStore().feasible()).isFalse();
        assertThat(out.recommended()).isEqualTo(PlanType.MULTI_STORE);
        assertThat(out.recommendedPlan().total()).isEqualByComparingTo(BigDecimal.valueOf(expected, 2));
        assertThat(out.summary()).noneMatch(s -> s.contains("may exist"));
    }

    @Test
    void oneStorePlanTakesTheDearerListingWhenItReachesACoupon() {
        Map<Long, StoreTerms> terms = Map.of(1L, terms(1, "0.00", null, "0.00", null, flat("SAVE50", "50.00", "200.00")));
        List<Offer> offers = List.of(offer(1, 1, 1, "190.00", "0"), offer(2, 1, 1, "200.00", "0"));

        OptimizationOutcome out = optimizer.optimize(List.of(demand(1, 1)), offers, terms, DEFAULTS, NOW);

        assertThat(out.singleStore().total()).isEqualByComparingTo("150.00"); // 200 - 50, not 190
        assertThat(out.storeCandidates().get(0).total()).isEqualByComparingTo("150.00");
    }

    @Test
    void oneStorePlanTakesTheDearerListingWhenItReachesTheMinimumOrder() {
        Map<Long, StoreTerms> terms = Map.of(1L, terms(1, "0.00", null, "0.00", "200.00"));
        List<Offer> offers = List.of(offer(1, 1, 1, "190.00", "0"), offer(2, 1, 1, "200.00", "0"));

        OptimizationOutcome out = optimizer.optimize(List.of(demand(1, 1)), offers, terms, DEFAULTS, NOW);

        assertThat(out.singleStore().total()).isEqualByComparingTo("200.00");
    }

    @Test
    void atTheStepLimitTheSimplerPlansStayAndTheUserIsTold() {
        List<Offer> offers = new ArrayList<>();
        List<Demand> demands = new ArrayList<>();
        for (long p = 1; p <= 4; p++) {
            demands.add(demand(p, 1));
            for (long s = 1; s <= 3; s++) {
                offers.add(offer(p * 10 + s, s, p, "10.00", "0"));
            }
        }
        OptimizationOutcome out = optimizer.optimize(demands, offers, Map.of(), new OptimizationConstraints(3, false, 5), NOW);

        assertThat(out.multiStore().status()).isEqualTo(PlanStatus.SKIPPED);
        assertThat(out.combinationsEvaluated()).isEqualTo(5);
        assertThat(out.feasible()).isTrue();
        assertThat(out.summary()).anyMatch(s -> s.contains("a cheaper one may exist"))
                .noneMatch(s -> s.startsWith("No mix of"));
    }

    @Test
    void atTheStepLimitItNeverClaimsThatNoPlanExists() {
        // Each store lacks one item and the lowest prices need three stores; two stores would do.
        List<Offer> offers = List.of(
                offer(1, 1, 1, "10.00", "0"), offer(2, 2, 1, "11.00", "0"),
                offer(3, 2, 2, "10.00", "0"), offer(4, 3, 2, "11.00", "0"),
                offer(5, 3, 3, "10.00", "0"), offer(6, 1, 3, "11.00", "0"));
        List<Demand> demands = List.of(demand(1, 1), demand(2, 1), demand(3, 1));

        OptimizationOutcome stopped = optimizer.optimize(demands, offers, Map.of(), new OptimizationConstraints(2, false, 5), NOW);
        assertThat(stopped.feasible()).isFalse();
        assertThat(stopped.summary().get(0)).contains("one may still exist").doesNotContain("No feasible plan");

        OptimizationOutcome finished = optimizer.optimize(demands, offers, Map.of(), new OptimizationConstraints(2, false, 50_000), NOW);
        assertThat(finished.recommendedPlan().total()).isEqualByComparingTo("31.00");
    }

    /**
     * Random small lists: the multi-store search must equal an independent brute force over every
     * assignment, and no plan may be cheaper than it. Fixed seed so failures are reproducible.
     */
    @RepeatedTest(300)
    void multiStoreEqualsBruteForceOnRandomSmallCases(org.junit.jupiter.api.RepetitionInfo info) {
        Random random = new Random(42L * info.getCurrentRepetition());
        int stores = 1 + random.nextInt(4);
        int products = 1 + random.nextInt(4);
        int maxStores = 1 + random.nextInt(3);
        Map<Long, StoreTerms> terms = new HashMap<>();
        for (long s = 1; s <= stores; s++) {
            List<Coupon> coupons = new ArrayList<>();
            if (random.nextBoolean()) {
                coupons.add(random.nextBoolean() ? flat("F" + s, money(random, 10, 80), money(random, 50, 400))
                        : percent("P" + s, String.valueOf(1 + random.nextInt(20)), random.nextBoolean()
                                ? money(random, 5, 60) : null, money(random, 50, 400)));
            }
            if (random.nextBoolean()) {
                Coupon c = flat("L" + s, money(random, 10, 80), money(random, 20, 200));
                coupons.add(new Coupon(c.code(), c.type(), c.value(), c.maxDiscount(), c.minSubtotal(), c.validFrom(),
                        c.validTo(), true, java.util.Set.of(1L + random.nextInt(products))));
            }
            terms.put(s, new StoreTerms(s, "Store " + s, inr(money(random, 0, 60)),
                    random.nextBoolean() ? inr(money(random, 100, 600)) : null, inr(money(random, 0, 20)),
                    random.nextInt(3) == 0 ? inr(money(random, 50, 300)) : null, coupons, true));
        }
        List<Offer> offers = new ArrayList<>();
        long listingId = 1;
        for (long p = 1; p <= products; p++) {
            for (long s = 1; s <= stores; s++) {
                int copies = random.nextInt(3); // 0, 1 or 2 listings of this product in this store
                for (int c = 0; c < copies; c++) {
                    offers.add(offer(listingId++, s, p, money(random, 20, 300), money(random, 0, 15)));
                }
            }
        }
        List<Demand> demands = new ArrayList<>();
        for (long p = 1; p <= products; p++) {
            demands.add(demand(p, 1 + random.nextInt(3)));
        }
        OptimizationConstraints constraints = new OptimizationConstraints(maxStores, false, 1_000_000);

        BigDecimal expected = bruteForce(demands, offers, terms, maxStores);
        boolean anyMissing = demands.stream().anyMatch(d -> offers.stream().noneMatch(o -> o.productId() == d.productId()));
        OptimizationOutcome out = optimizer.optimize(demands, offers, terms, constraints, NOW);

        if (anyMissing || expected == null) {
            assertThat(out.multiStore().feasible()).isFalse();
            return;
        }
        assertThat(out.multiStore().total()).isEqualByComparingTo(expected);
        assertThat(out.recommendedPlan().total()).isEqualByComparingTo(expected);
        assertThat(out.multiStore().storeCount()).isLessThanOrEqualTo(maxStores);
        if (out.baseline().feasible()) {
            assertThat(out.baseline().total()).isGreaterThanOrEqualTo(expected);
        }
        if (out.singleStore().feasible()) {
            assertThat(out.singleStore().total()).isGreaterThanOrEqualTo(expected);
        }
        BigDecimal oneStore = bruteForce(demands, offers, terms, 1);
        assertThat(out.singleStore().feasible()).isEqualTo(oneStore != null);
        if (oneStore != null) {
            assertThat(out.singleStore().total()).isEqualByComparingTo(oneStore);
        }
    }

    /** Plain odometer over all assignments; no pruning, no ordering, shares only the cost calculator. */
    private static BigDecimal bruteForce(List<Demand> demands, List<Offer> offers, Map<Long, StoreTerms> terms,
                                         int maxStores) {
        List<List<Offer>> options = demands.stream()
                .map(d -> offers.stream().filter(o -> o.productId() == d.productId()).toList())
                .toList();
        if (options.stream().anyMatch(List::isEmpty)) {
            return null;
        }
        EffectiveCostCalculator calc = new EffectiveCostCalculator();
        int[] idx = new int[demands.size()];
        BigDecimal best = null;
        while (true) {
            Map<Long, List<Line>> byStore = new TreeMap<>();
            for (int i = 0; i < idx.length; i++) {
                Offer o = options.get(i).get(idx[i]);
                byStore.computeIfAbsent(o.storeId(), k -> new ArrayList<>()).add(new Line(demands.get(i), o));
            }
            if (byStore.size() <= maxStores) {
                BigDecimal total = BigDecimal.ZERO;
                boolean ok = true;
                for (var e : byStore.entrySet()) {
                    OrderCost cost = calc.price(terms.get(e.getKey()), e.getValue(), NOW);
                    ok &= cost.meetsMinimum();
                    total = total.add(cost.total());
                }
                if (ok && (best == null || total.compareTo(best) < 0)) {
                    best = total;
                }
            }
            int k = 0;
            while (k < idx.length && ++idx[k] == options.get(k).size()) {
                idx[k++] = 0;
            }
            if (k == idx.length) {
                return best;
            }
        }
    }

    private static String money(Random random, int min, int max) {
        int paise = min * 100 + random.nextInt((max - min) * 100 + 1);
        return BigDecimal.valueOf(paise, 2).toPlainString();
    }

    @SuppressWarnings("unused")
    private static String describe(List<Offer> offers) {
        return offers.stream().map(Offer::toString).collect(Collectors.joining("\n"));
    }
}
