package com.nexora.optimization.engine;

import com.nexora.pricing.service.Freshness;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Builds three plans for a shopping list and recommends the cheapest feasible one.
 * <ol>
 *   <li>BASELINE: per item, the offer with the lowest price + item shipping, chosen independently,
 *       then priced as real store orders (delivery, fees, coupons, minimum order).</li>
 *   <li>SINGLE_STORE: every store that carries all items, each priced as one order.</li>
 *   <li>MULTI_STORE: exhaustive depth-first search over every assignment of items to offers, using at
 *       most {@code maxStores} stores. It only runs when the number of assignments is within
 *       {@code maxCombinations}; otherwise it is reported as SKIPPED. Because it is exhaustive, it
 *       is exact for the cost model, including free-delivery thresholds and coupons that make
 *       greedy choices wrong.</li>
 * </ol>
 * Ties are broken by fewer stores, then by the deterministic enumeration order (cheapest offer first,
 * then lowest listing id). Pure: no I/O, the clock is an argument.
 */
public final class ShoppingOptimizer {

    public static final String ALGORITHM_VERSION = "plans-v1";

    private static final Comparator<Offer> OFFER_ORDER = Comparator
            .comparing(Offer::unitItemCost)
            .thenComparingLong(Offer::listingId);

    private final EffectiveCostCalculator calculator = new EffectiveCostCalculator();

    public OptimizationOutcome optimize(List<Demand> demands, List<Offer> offers, Map<Long, StoreTerms> terms,
                                        OptimizationConstraints constraints, Instant now) {
        if (demands.isEmpty()) {
            throw new IllegalArgumentException("The shopping list has no items");
        }
        int staleExcluded = 0;
        Map<Long, List<Offer>> optionsByProduct = new HashMap<>();
        for (Offer offer : offers) {
            if (constraints.excludeStale() && offer.freshness() == Freshness.STALE) {
                staleExcluded++;
                continue;
            }
            optionsByProduct.computeIfAbsent(offer.productId(), k -> new ArrayList<>()).add(offer);
        }
        optionsByProduct.values().forEach(list -> list.sort(OFFER_ORDER));
        int considered = optionsByProduct.values().stream().mapToInt(List::size).sum();

        List<String> unavailable = demands.stream()
                .filter(d -> optionsByProduct.getOrDefault(d.productId(), List.of()).isEmpty())
                .map(Demand::productName)
                .toList();
        if (!unavailable.isEmpty()) {
            String why = "No valid offer for: " + String.join(", ", unavailable)
                    + " (offers must be matched, in stock, in INR" + (constraints.excludeStale() ? " and not stale" : "")
                    + ")";
            List<String> reason = List.of(why);
            return new OptimizationOutcome(null,
                    Plan.notFeasible(PlanType.BASELINE, PlanStatus.INFEASIBLE, List.of(), reason),
                    Plan.notFeasible(PlanType.SINGLE_STORE, PlanStatus.INFEASIBLE, List.of(), reason),
                    Plan.notFeasible(PlanType.MULTI_STORE, PlanStatus.INFEASIBLE, List.of(), reason),
                    List.of(), unavailable,
                    List.of("No feasible plan. " + why + ". Remove the item or import an offer for it."),
                    List.of(), 0, considered, staleExcluded);
        }

        Plan baseline = baseline(demands, optionsByProduct, terms, constraints, now);
        List<StoreCandidate> candidates = new ArrayList<>();
        Plan single = singleStore(demands, optionsByProduct, terms, now, candidates);
        long[] evaluated = {0};
        Plan multi = multiStore(demands, optionsByProduct, terms, constraints, now, evaluated);

        Plan best = null;
        for (Plan plan : List.of(single, baseline, multi)) {
            if (plan.feasible() && (best == null || isBetter(plan.total(), plan.storeCount(), best))) {
                best = plan;
            }
        }
        List<String> summary = summarize(best, baseline, single, multi);
        List<String> warnings = best == null ? List.of() : warnings(best);
        return new OptimizationOutcome(best == null ? null : best.type(), baseline, single, multi, candidates,
                List.of(), summary, warnings, evaluated[0], considered, staleExcluded);
    }

    // ---------------------------------------------------------------- baseline

    private Plan baseline(List<Demand> demands, Map<Long, List<Offer>> options, Map<Long, StoreTerms> terms,
                          OptimizationConstraints constraints, Instant now) {
        List<Line> lines = demands.stream()
                .map(d -> new Line(d, options.get(d.productId()).get(0)))
                .toList();
        List<OrderCost> orders = priceByStore(lines, terms, now);
        List<String> explanation = new ArrayList<>();
        explanation.add("Picks the cheapest offer (price + item shipping) for each item independently, then adds "
                + "each store's delivery fee, order fee and best coupon. Simple and transparent, but it ignores "
                + "how order-level charges interact.");
        List<String> problems = new ArrayList<>();
        orders.stream().filter(o -> !o.meetsMinimum())
                .forEach(o -> problems.add(o.storeName() + " order is below its minimum order value"));
        if (orders.size() > constraints.maxStores()) {
            problems.add("Uses " + orders.size() + " stores; the limit is " + constraints.maxStores());
        }
        if (!problems.isEmpty()) {
            explanation.addAll(problems);
            return Plan.notFeasible(PlanType.BASELINE, PlanStatus.INFEASIBLE, orders, explanation);
        }
        return new Plan(PlanType.BASELINE, PlanStatus.FEASIBLE, sum(orders), orders, explanation);
    }

    // ------------------------------------------------------------ single store

    private Plan singleStore(List<Demand> demands, Map<Long, List<Offer>> options, Map<Long, StoreTerms> terms,
                             Instant now, List<StoreCandidate> candidates) {
        Map<Long, String> stores = new TreeMap<>();
        options.values().forEach(list -> list.forEach(o -> stores.putIfAbsent(o.storeId(), o.storeName())));

        OrderCost bestOrder = null;
        for (Map.Entry<Long, String> store : stores.entrySet()) {
            List<Line> lines = new ArrayList<>();
            List<String> missing = new ArrayList<>();
            for (Demand demand : demands) {
                options.get(demand.productId()).stream()
                        .filter(o -> o.storeId() == store.getKey())
                        .findFirst() // options are sorted, so this is the store's cheapest offer
                        .ifPresentOrElse(o -> lines.add(new Line(demand, o)), () -> missing.add(demand.productName()));
            }
            if (!missing.isEmpty()) {
                candidates.add(new StoreCandidate(store.getKey(), store.getValue(),
                        StoreCandidate.Status.MISSING_ITEMS, null, missing));
                continue;
            }
            OrderCost order = calculator.price(termsFor(terms, store.getKey(), store.getValue()), lines, now);
            if (!order.meetsMinimum()) {
                candidates.add(new StoreCandidate(store.getKey(), store.getValue(),
                        StoreCandidate.Status.BELOW_MINIMUM, order.total(), List.of()));
                continue;
            }
            candidates.add(new StoreCandidate(store.getKey(), store.getValue(),
                    StoreCandidate.Status.FEASIBLE, order.total(), List.of()));
            if (bestOrder == null || order.total().compareTo(bestOrder.total()) < 0) {
                bestOrder = order;
            }
        }
        long feasibleStores = candidates.stream().filter(c -> c.status() == StoreCandidate.Status.FEASIBLE).count();
        if (bestOrder == null) {
            List<String> why = new ArrayList<>();
            why.add("No single store can supply the whole list.");
            candidates.forEach(c -> why.add(c.storeName() + ": " + (c.status() == StoreCandidate.Status.MISSING_ITEMS
                    ? "missing " + String.join(", ", c.missingProducts())
                    : "below its minimum order value")));
            return Plan.notFeasible(PlanType.SINGLE_STORE, PlanStatus.INFEASIBLE, List.of(), why);
        }
        return new Plan(PlanType.SINGLE_STORE, PlanStatus.FEASIBLE, bestOrder.total(), List.of(bestOrder),
                List.of("Buys every item from " + bestOrder.storeName() + " in one order (one delivery). "
                        + feasibleStores + " of " + stores.size() + " stores can supply the whole list; "
                        + bestOrder.storeName() + " is the cheapest of them."));
    }

    // ------------------------------------------------------------- multi store

    private Plan multiStore(List<Demand> demands, Map<Long, List<Offer>> options, Map<Long, StoreTerms> terms,
                            OptimizationConstraints constraints, Instant now, long[] evaluated) {
        long space = 1;
        for (Demand demand : demands) {
            space = Math.multiplyExact(space, Math.min(options.get(demand.productId()).size(),
                    constraints.maxCombinations() + 1));
            if (space > constraints.maxCombinations()) {
                return Plan.notFeasible(PlanType.MULTI_STORE, PlanStatus.SKIPPED, List.of(),
                        List.of("Skipped: more than " + constraints.maxCombinations()
                                + " store assignments to check. Showing the baseline and single-store plans only."));
            }
        }
        Search search = new Search(demands, options, terms, constraints.maxStores(), now);
        search.run(0);
        evaluated[0] = search.evaluated;
        if (search.bestOrders == null) {
            return Plan.notFeasible(PlanType.MULTI_STORE, PlanStatus.INFEASIBLE, List.of(),
                    List.of("Checked all " + search.evaluated + " assignments using at most " + constraints.maxStores()
                            + " store(s); none meets every store's minimum order value."));
        }
        return new Plan(PlanType.MULTI_STORE, PlanStatus.FEASIBLE, search.bestTotal, search.bestOrders,
                List.of("Checked all " + search.evaluated + " ways to assign items to offers using at most "
                        + constraints.maxStores() + " store(s), including delivery thresholds, fees, minimum orders "
                        + "and coupons. This is the cheapest of them; it uses " + search.bestOrders.size()
                        + " store(s)."));
    }

    /** Depth-first enumeration; prunes branches that would exceed maxStores. */
    private final class Search {
        private final List<Demand> demands;
        private final Map<Long, List<Offer>> options;
        private final Map<Long, StoreTerms> terms;
        private final int maxStores;
        private final Instant now;
        private final Offer[] chosen;
        private final Map<Long, Integer> storeUse = new HashMap<>();
        long evaluated;
        BigDecimal bestTotal;
        List<OrderCost> bestOrders;

        Search(List<Demand> demands, Map<Long, List<Offer>> options, Map<Long, StoreTerms> terms, int maxStores,
               Instant now) {
            this.demands = demands;
            this.options = options;
            this.terms = terms;
            this.maxStores = maxStores;
            this.now = now;
            this.chosen = new Offer[demands.size()];
        }

        void run(int index) {
            if (index == demands.size()) {
                evaluate();
                return;
            }
            for (Offer offer : options.get(demands.get(index).productId())) {
                boolean newStore = !storeUse.containsKey(offer.storeId());
                if (newStore && storeUse.size() == maxStores) {
                    continue;
                }
                chosen[index] = offer;
                storeUse.merge(offer.storeId(), 1, Integer::sum);
                run(index + 1);
                if (storeUse.merge(offer.storeId(), -1, Integer::sum) == 0) {
                    storeUse.remove(offer.storeId());
                }
            }
        }

        private void evaluate() {
            evaluated++;
            List<Line> lines = new ArrayList<>(demands.size());
            for (int i = 0; i < chosen.length; i++) {
                lines.add(new Line(demands.get(i), chosen[i]));
            }
            List<OrderCost> orders = priceByStore(lines, terms, now);
            for (OrderCost order : orders) {
                if (!order.meetsMinimum()) {
                    return;
                }
            }
            BigDecimal total = sum(orders);
            if (bestOrders == null || total.compareTo(bestTotal) < 0
                    || (total.compareTo(bestTotal) == 0 && orders.size() < bestOrders.size())) {
                bestTotal = total;
                bestOrders = orders;
            }
        }
    }

    // ----------------------------------------------------------------- helpers

    private List<OrderCost> priceByStore(List<Line> lines, Map<Long, StoreTerms> terms, Instant now) {
        Map<Long, List<Line>> byStore = new TreeMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        for (Line line : lines) {
            byStore.computeIfAbsent(line.offer().storeId(), k -> new ArrayList<>()).add(line);
            names.putIfAbsent(line.offer().storeId(), line.offer().storeName());
        }
        List<OrderCost> orders = new ArrayList<>(byStore.size());
        byStore.forEach((storeId, storeLines) ->
                orders.add(calculator.price(termsFor(terms, storeId, names.get(storeId)), storeLines, now)));
        return orders;
    }

    private static StoreTerms termsFor(Map<Long, StoreTerms> terms, long storeId, String storeName) {
        StoreTerms t = terms.get(storeId);
        return t != null ? t : StoreTerms.noRules(storeId, storeName);
    }

    private static BigDecimal sum(List<OrderCost> orders) {
        return orders.stream().map(OrderCost::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    private static boolean isBetter(BigDecimal total, int stores, Plan current) {
        int cmp = total.compareTo(current.total());
        return cmp < 0 || (cmp == 0 && stores < current.storeCount());
    }

    private static List<String> summarize(Plan best, Plan baseline, Plan single, Plan multi) {
        List<String> summary = new ArrayList<>();
        if (best == null) {
            summary.add("No feasible plan: every option breaks a minimum order value or the store limit. "
                    + "Add items, raise the store limit, or remove an item.");
            return summary;
        }
        summary.add("Recommended: " + label(best.type()) + " plan, " + Money.format(best.total()) + " with "
                + best.storeCount() + " store" + (best.storeCount() == 1 ? "" : "s") + ".");
        if (best.storeCount() > 1 && single.feasible() && best.total().compareTo(single.total()) < 0) {
            summary.add("Splitting the order saves " + Money.format(single.total().subtract(best.total()))
                    + " versus the best single store (" + single.orders().get(0).storeName() + "), but needs "
                    + best.storeCount() + " separate deliveries.");
        } else if (single.feasible() && best.type() != PlanType.SINGLE_STORE
                && best.total().compareTo(single.total()) == 0) {
            summary.add("The best single store costs the same.");
        } else if (best.type() == PlanType.SINGLE_STORE && multi.feasible()) {
            summary.add("No combination of stores is cheaper than buying everything from "
                    + best.orders().get(0).storeName() + ".");
        }
        if (best.type() == PlanType.BASELINE && multi.feasible()) {
            summary.add("The exhaustive multi-store search found nothing cheaper, so the greedy choice is optimal here.");
        }
        if (baseline.feasible() && best.total().compareTo(baseline.total()) < 0) {
            summary.add("The greedy baseline would cost " + Money.format(baseline.total()) + "; the recommended plan saves "
                    + Money.format(baseline.total().subtract(best.total()))
                    + " by accounting for delivery thresholds, fees and coupons.");
        } else if (!baseline.feasible()) {
            summary.add("The greedy baseline is not feasible: " + String.join("; ",
                    baseline.explanation().subList(1, baseline.explanation().size())) + ".");
        }
        if (multi.status() == PlanStatus.SKIPPED) {
            summary.add("The multi-store search was skipped because the list has too many offer combinations; "
                    + "a cheaper split may exist.");
        }
        return summary;
    }

    private static List<String> warnings(Plan plan) {
        List<String> warnings = new ArrayList<>();
        long stale = 0;
        long aging = 0;
        boolean synthetic = false;
        boolean noRules = false;
        for (OrderCost order : plan.orders()) {
            for (Line line : order.lines()) {
                if (line.offer().freshness() == Freshness.STALE) {
                    stale++;
                } else if (line.offer().freshness() == Freshness.AGING) {
                    aging++;
                }
                synthetic |= line.offer().synthetic();
            }
            noRules |= order.notes().stream().anyMatch(n -> n.startsWith("No delivery, fee"));
        }
        if (stale > 0) {
            warnings.add(stale + " price(s) in this plan are STALE (last observed more than the stale window ago); "
                    + "the real price may differ. Re-import or exclude stale offers.");
        }
        if (aging > 0) {
            warnings.add(aging + " price(s) in this plan are AGING (not observed in the last day).");
        }
        if (synthetic) {
            warnings.add("Uses synthetic demo prices, not real market data.");
        }
        if (noRules) {
            warnings.add("At least one store has no delivery/fee rules on record; its order-level charges are unknown.");
        }
        return warnings;
    }

    private static String label(PlanType type) {
        return switch (type) {
            case BASELINE -> "baseline";
            case SINGLE_STORE -> "single-store";
            case MULTI_STORE -> "multi-store";
        };
    }
}
